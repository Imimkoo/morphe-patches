package app.morphe.patches.youtube.video.playerresponse

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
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
        "Ljava/lang/String;", // 0: video ID
        "[B",                 // 1: player-response protobuf bytes
        "Ljava/lang/String;",
        "Ljava/lang/String;", // 3: playlist ID
        "I",
        "Z",
        "I",
        "Lbjsb;",
        "Ljava/util/Set;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Lamcq;",
        "Z",                  // 12: opening/playing state
        "Z",
        "Z",
        "Lj$/time/Duration;"
    )

    private fun targetMethod(
        isStatic: Boolean = false,
        registers: Int = if (isStatic) 20 else 20
    ): MutableMethod {
        val parameters = currentTargetParameters().joinToString("")
        val staticFlag = if (isStatic) "static " else ""
        val receiverCall = if (isStatic) "" else "invoke-virtual { p0 }, Laqyr;->touch()V"
        val smali = """
            .class public Laqyr;
            .super Ljava/lang/Object;
            .method public ${staticFlag}b($parameters)V
                .registers $registers
                $receiverCall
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

        val moves = instructions.subList(callIndex - parameterIndexes.size, callIndex)
            .map { it as TwoRegisterInstruction }
        assertEquals(parameterIndexes.map { method.p0Register + it }, moves.map { it.registerB })

        val callRegisters = listOf(call.registerC, call.registerD, call.registerE)
            .take(parameterIndexes.size)
        assertEquals(callRegisters, moves.map { it.registerA })

        // Verify the source register's declared method-parameter type against the invoked
        // bridge descriptor. This checks both register mapping and reference/primitive types.
        val reference = (instructions[callIndex] as ReferenceInstruction).reference as MethodReference
        val registerOffset = playerResponseParameterRegisterOffset(method.accessFlags)
        val sourceParameterTypes = parameterIndexes.map { index ->
            method.parameterTypes[index - registerOffset].toString()
        }
        assertEquals(reference.parameterTypes.map(CharSequence::toString), sourceParameterTypes)
    }

    @Test
    fun acceptsTheYouTube2135448ParameterLayout() {
        validatePlayerResponseParameters(currentTargetParameters(), 0, 1, 3, 12)
    }

    @Test
    fun rejectsStringWhereTheProtobufByteArrayMustBe() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[1] = "Ljava/lang/String;"
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(incorrect, 0, 1, 3, 12)
        }
    }

    @Test
    fun rejectsAChangedPlaybackStateParameter() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[12] = "Ljava/lang/String;"
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(incorrect, 0, 1, 3, 12)
        }
    }

    @Test
    fun rejectsAnOutOfRangeParameterPosition() {
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(currentTargetParameters(), 0, 30, 3, 12)
        }
    }

    @Test
    fun rejectsAnInvalidPlaylistIdParameter() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[3] = "[B"
        assertFailsWith<PatchException> {
            validatePlayerResponseParameters(incorrect, 0, 1, 3, 12)
        }
    }

    @Test
    fun detectsStaticAndInstanceParameterRegisterOffsets() {
        val instance = targetMethod()
        val static = targetMethod(isStatic = true)
        assertEquals(1, playerResponseParameterRegisterOffset(instance.accessFlags))
        assertEquals(0, playerResponseParameterRegisterOffset(static.accessFlags))
    }

    @Test
    fun instanceMethodUsesTheReceiverOffsetAndPreservesTheReceiver() {
        val method = targetMethod()
        assertEquals(3, method.p0Register)
        val descriptor = "LBridge;->rewrite([BLjava/lang/String;Z)[B"
        method.addInstructions(0, protoBufferHookInstructions(descriptor, 12, 1))

        assertHookArguments(method, descriptor, listOf(2, 1, 13))

        val originalCall = method.instructions.first { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference
            reference is MethodReference && reference.toString() == "Laqyr;->touch()V"
        } as FiveRegisterInstruction
        assertEquals(method.p0Register, originalCall.registerC)
    }

    @Test
    fun staticMethodUsesTheFirstArgumentAsP0NotTheReceiver() {
        val method = targetMethod(isStatic = true, registers = 16)
        assertEquals(0, method.p0Register)
        val descriptor = "LBridge;->rewrite([BLjava/lang/String;Z)[B"
        method.addInstructions(0, protoBufferHookInstructions(descriptor, 12, 0))

        // A static target has no receiver: p0 is the video ID and p1 is the byte array.
        assertHookArguments(method, descriptor, listOf(1, 0, 12))
    }

    @Test
    fun temporaryRegistersAreAllocatedWhenAnInstanceMethodHasNoLocalRegisters() {
        val method = targetMethod(registers = 17)
        assertEquals(0, method.p0Register)
        val descriptor = "LBridge;->rewrite([BLjava/lang/String;Z)[B"
        method.addInstructions(0, protoBufferHookInstructions(descriptor, 12, 1))

        // The temporary-register allocator must create scratch registers and shift parameters,
        // never overwrite v0/the receiver when the original method had zero locals.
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
        videoMethod.addInstructions(0, videoIdHookInstructions(videoDescriptor, 12, 1))
        assertHookArguments(videoMethod, videoDescriptor, listOf(1, 13))

        val playlistMethod = targetMethod()
        val playlistDescriptor = "LBridge;->playlistId(Ljava/lang/String;Z)V"
        playlistMethod.addInstructions(0, playlistIdHookInstructions(playlistDescriptor, 12, 1))
        assertHookArguments(playlistMethod, playlistDescriptor, listOf(4, 13))
    }

    @Test
    fun adultWatchResponseBridgeUsesTheNativePlayerResponseParameters() {
        val method = targetMethod()
        val descriptor =
            "Lapp/morphe/extension/youtube/patches/adult/AdultWatchResponseBridge;->rewrite([BLjava/lang/String;Z)[B"
        method.addInstructions(0, protoBufferHookInstructions(descriptor, 12, 1))
        assertHookArguments(method, descriptor, listOf(2, 1, 13))
    }

    @Test
    fun allPlayerResponseHooksRemainCorrectWhenInsertedTogether() {
        val method = targetMethod()
        val afterDescriptor = "LBridge;->rewriteAfter([BLjava/lang/String;Z)[B"
        val playlistDescriptor = "LBridge;->playlistId(Ljava/lang/String;Z)V"
        val videoDescriptor = "LBridge;->videoId(Ljava/lang/String;Z)V"
        val beforeDescriptor = "LBridge;->rewriteBefore([BLjava/lang/String;Z)[B"

        method.addInstructions(0, protoBufferHookInstructions(afterDescriptor, 12, 1))
        method.addInstructions(0, playlistIdHookInstructions(playlistDescriptor, 12, 1))
        method.addInstructions(0, videoIdHookInstructions(videoDescriptor, 12, 1))
        method.addInstructions(0, protoBufferHookInstructions(beforeDescriptor, 12, 1))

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
