package app.morphe.patches.youtube.misc.adult

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AdultRelatedResponseHookTest {
    private fun methodWithHighReturnRegister(): MutableMethod {
        val smali = """
            .class public LRelatedResponseTest;
            .super Ljava/lang/Object;
            .method public static read()Ljava/util/List;
                .registers 20
                const/4 v0, 0x0
                return-object v19
            .end method
        """.trimIndent()

        val lexer = smaliFlexLexer(StringReader(smali), 34)
        val tokens = CommonTokenStream(lexer)
        val parser = smaliParser(tokens)
        val tree = parser.smali_file().tree
        check(lexer.numberOfSyntaxErrors == 0 && parser.numberOfSyntaxErrors == 0) {
            "Invalid related-response test method:\n$smali"
        }

        val nodes = CommonTreeNodeStream(tree)
        nodes.tokenStream = tokens
        val walker = smaliTreeWalker(nodes)
        walker.setDexBuilder(DexBuilder(Opcodes.getDefault()))
        return walker.smali_file().methods.first().toMutable()
    }

    @Test
    fun movesHighReturnRegisterThroughATemporaryRegisterAndRestoresIt() {
        val method = methodWithHighReturnRegister()
        val originalRegisterCount = method.implementation!!.registerCount
        method.addInstructions(1, relatedResponseHookInstructions(19))

        val instructions = method.instructions
        val callIndex = instructions.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference
            reference is MethodReference
                    && reference.definingClass ==
                    "Lapp/morphe/extension/youtube/patches/adult/AdultNextResponseBridge;"
                    && reference.name == "rewrite"
        }
        assertTrue(callIndex > 0, "Related-response bridge invocation was not injected")

        val call = instructions[callIndex] as FiveRegisterInstruction
        assertEquals(1, call.registerCount)

        val moveIntoTemporary = instructions[callIndex - 1] as TwoRegisterInstruction
        assertEquals(19, moveIntoTemporary.registerB)
        assertNotEquals(19, moveIntoTemporary.registerA)
        assertTrue(moveIntoTemporary.registerA < 16)

        val resultMove = instructions[callIndex + 1] as TwoRegisterInstruction
        assertEquals(call.registerC, resultMove.registerA)

        val moveBack = instructions[callIndex + 2] as TwoRegisterInstruction
        assertEquals(19, moveBack.registerA)
        assertEquals(resultMove.registerA, moveBack.registerB)

        val returnInstruction = instructions.last() as OneRegisterInstruction
        assertEquals(19, returnInstruction.registerA)
        assertTrue(method.implementation!!.registerCount >= originalRegisterCount)
    }
}
