package app.morphe.patches.youtube.video.playerresponse

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder
import com.android.tools.smali.smali.smaliFlexLexer
import com.android.tools.smali.smali.smaliParser
import com.android.tools.smali.smali.smaliTreeWalker
import org.antlr.runtime.CommonTokenStream
import org.antlr.runtime.tree.CommonTreeNodeStream
import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PlayerResponseMethodHookParameterTest {
    private fun currentTargetParameters(): List<String> = listOf(
        "Ljava/lang/String;", // 1: video ID
        "[B",                 // 2: player-response protobuf bytes
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "I",
        "Z",
        "I",
        "Lbjsb;",
        "Ljava/util/Set;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Lamcq;",
        "Z",                  // 13: opening/playing state
        "Z",
        "Z",
        "Lj$/time/Duration;"
    )

    private fun targetMethod(): MutableMethod {
        val parameters = currentTargetParameters().joinToString("")
        val smali = """
            .class public Laqyr;
            .super Ljava/lang/Object;
            .method public b($parameters)V
                .registers 20
                invoke-virtual {p0}, Laqyr;->touch()V
                return-void
            .end method
        """.trimIndent()

        val lexer = smaliFlexLexer(StringReader(smali), 34)
        val tokens = CommonTokenStream(lexer)
        val parser = smaliParser(tokens)
        val tree = parser.smali_file().tree
        check(lexer.numberOfSyntaxErrors == 0 && parser.numberOfSyntaxErrors == 0) {
            "Invalid player-response test method:\n$smali"
        }

        val nodes = CommonTreeNodeStream(tree)
        nodes.tokenStream = tokens
        val walker = smaliTreeWalker(nodes)
        walker.setDexBuilder(DexBuilder(Opcodes.getDefault()))
        return walker.smali_file().methods.first().toMutable()
    }

    private fun assertHookArguments(
        method: MutableMethod,
        descriptor: String,
        parameterIndexes: List<Int>
    ) {
        val instructions = method.instructions
        val callIndex = instructions.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference
            reference is MethodReference && reference.toString() == descriptor
        }
        assertTrue(callIndex >= parameterIndexes.size, "Hook call was not generated: $descriptor")

        val call = instructions[callIndex] as FiveRegisterInstruction
        assertEquals(parameterIndexes.size, call.registerCount)

        // The temporary-register allocator must copy the intended pX parameters, in descriptor
        // order, into the registers passed to the invoke. This checks emitted instructions rather
        // than only checking the method's parameter declaration.
        val moves = instructions.subList(callIndex - parameterIndexes.size, callIndex)
            .map { it as TwoRegisterInstruction }
        assertEquals(parameterIndexes.map { method.p0Register + it }, moves.map { it.registerB })

        val callRegisters = listOf(call.registerC, call.registerD, call.registerE)
            .take(parameterIndexes.size)
        assertEquals(callRegisters, moves.map { it.registerA })
    }

    @Test
    fun acceptsTheYouTube2135448ParameterLayout() {
        validatePlayerResponseParameters(
            currentTargetParameters(),
            videoIdParameter = 1,
            protoBufferParameter = 2,
            playlistIdParameter = 4,
            playbackStateParameter = 13
        )
    }

    @Test
    fun rejectsStringWhereTheProtobufByteArrayMustBe() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[1] = "Ljava/lang/String;"
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(incorrect, 1, 2, 4, 13)
        }
    }

    @Test
    fun rejectsAChangedPlaybackStateParameter() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[12] = "Ljava/lang/String;"
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(incorrect, 1, 2, 4, 13)
        }
    }

    @Test
    fun rejectsAnOutOfRangeParameterPosition() {
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(currentTargetParameters(), 1, 20, 4, 13)
        }
    }

    @Test
    fun rejectsAnInvalidPlaylistIdParameter() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[3] = "[B"
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(incorrect, 1, 2, 4, 13)
        }
    }

    @Test
    fun protoBufferHookUsesTypedTemporariesAndDoesNotOverwriteTheReceiver() {
        val method = targetMethod()
        val descriptor = "LBridge;->rewrite([BLjava/lang/String;Z)[B"

        // This target has only three local registers; v3 is p0 (the receiver). The old manual
        // v0-v3 copy path overwrote p0 with the boolean argument before the original method ran.
        assertEquals(3, method.p0Register)
        method.addInstructions(0, protoBufferHookInstructions(descriptor, 13))

        assertHookArguments(method, descriptor, listOf(2, 1, 13))

        val originalCall = method.instructions.first { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference
            reference is MethodReference && reference.toString() == "Laqyr;->touch()V"
        } as FiveRegisterInstruction
        assertEquals(method.p0Register, originalCall.registerC)
    }

    @Test
    fun videoIdAndPlaylistHooksUseTheirDeclaredStringAndBooleanParameters() {
        val videoMethod = targetMethod()
        val videoDescriptor = "LBridge;->videoId(Ljava/lang/String;Z)V"
        videoMethod.addInstructions(0, videoIdHookInstructions(videoDescriptor, 13))
        assertHookArguments(videoMethod, videoDescriptor, listOf(1, 13))

        val playlistMethod = targetMethod()
        val playlistDescriptor = "LBridge;->playlistId(Ljava/lang/String;Z)V"
        playlistMethod.addInstructions(0, playlistIdHookInstructions(playlistDescriptor, 13))
        assertHookArguments(playlistMethod, playlistDescriptor, listOf(4, 13))
    }

    @Test
    fun allPlayerResponseHooksRemainCorrectWhenInsertedTogether() {
        val method = targetMethod()
        val afterDescriptor = "LBridge;->rewriteAfter([BLjava/lang/String;Z)[B"
        val playlistDescriptor = "LBridge;->playlistId(Ljava/lang/String;Z)V"
        val videoDescriptor = "LBridge;->videoId(Ljava/lang/String;Z)V"
        val beforeDescriptor = "LBridge;->rewriteBefore([BLjava/lang/String;Z)[B"

        // Match the production insertion order: after-buffer hooks, playlist, video ID,
        // then before-video-ID buffer hooks. Every insertion occurs at method index zero.
        method.addInstructions(0, protoBufferHookInstructions(afterDescriptor, 13))
        method.addInstructions(0, playlistIdHookInstructions(playlistDescriptor, 13))
        method.addInstructions(0, videoIdHookInstructions(videoDescriptor, 13))
        method.addInstructions(0, protoBufferHookInstructions(beforeDescriptor, 13))

        assertHookArguments(method, beforeDescriptor, listOf(2, 1, 13))
        assertHookArguments(method, videoDescriptor, listOf(1, 13))
        assertHookArguments(method, playlistDescriptor, listOf(4, 13))
        assertHookArguments(method, afterDescriptor, listOf(2, 1, 13))

        val originalCall = method.instructions.first { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference
            reference is MethodReference && reference.toString() == "Laqyr;->touch()V"
        } as FiveRegisterInstruction
        assertEquals(method.p0Register, originalCall.registerC)
    }

}
