package app.morphe.patches.youtube.video.playerresponse

import app.morphe.patcher.patch.PatchException
import org.junit.Test

class PlayerResponseMethodHookParameterTest {
    private fun currentTargetParameters(): List<String> = listOf(
        "Ljava/lang/String;", // 1: video ID
        "[B",                 // 2: player-response protobuf bytes
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "I",
        "Z",
        "I",
        "Ljava/lang/Object;",
        "Ljava/util/Set;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/Object;",
        "Z",                  // 13: opening/playing state
        "Z",
        "Z",
        "Lj$/time/Duration;"
    )

    @Test
    fun acceptsTheYouTube2135448ParameterLayout() {
        validatePlayerResponseParameters(
            currentTargetParameters(),
            videoIdParameter = 1,
            protoBufferParameter = 2,
            playbackStateParameter = 13
        )
    }

    @Test(expected = PatchException::class)
    fun rejectsStringWhereTheProtobufByteArrayMustBe() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[1] = "Ljava/lang/String;"
        validatePlayerResponseParameters(incorrect, 1, 2, 13)
    }

    @Test(expected = PatchException::class)
    fun rejectsAChangedPlaybackStateParameter() {
        val incorrect = currentTargetParameters().toMutableList()
        incorrect[12] = "Ljava/lang/String;"
        validatePlayerResponseParameters(incorrect, 1, 2, 13)
    }

    @Test(expected = PatchException::class)
    fun rejectsAnOutOfRangeParameterPosition() {
        validatePlayerResponseParameters(currentTargetParameters(), 1, 20, 13)
    }
}
