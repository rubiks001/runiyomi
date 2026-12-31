package runiyomi.brand

import androidx.compose.ui.geometry.Offset
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs
import kotlin.math.round

class CubeScenesTest {

    @ParameterizedTest
    @EnumSource(CubeScene::class, names = ["FULL"], mode = EnumSource.Mode.EXCLUDE)
    fun `starts and ends with the cube as in the logo`(scene: CubeScene) {
        for (run in 0..5) {
            assertAtRest(scene.poseAt(run * scene.seconds + 0.001f))
            assertAtRest(scene.poseAt((run + 1) * scene.seconds - 0.001f))
        }
    }

    @ParameterizedTest
    @EnumSource(CubeScene::class)
    fun `never moves at an impossible speed`(scene: CubeScene) {
        var last = scene.poseAt(0f)
        var time = 0f
        while (time < scene.seconds * 2) {
            time += STEP
            val pose = scene.poseAt(time)
            // The start of the next run may count its turns from another number
            val turned = abs(pose.top - last.top) % 90
            val isSmooth = minOf(turned, 90 - turned) < 25
            isSmooth shouldBe true
            (abs(pose.lift - last.lift) < 0.35f) shouldBe true
            last = pose
        }
    }

    private fun assertAtRest(pose: CubePose) {
        for (turn in listOf(pose.top, pose.bottom)) turn - 90 * round(turn / 90) shouldBe (0f plusOrMinus 0.5f)
        for (roll in listOf(pose.topRoll, pose.bottomRoll)) roll - round(roll) shouldBe (0f plusOrMinus 0.01f)
        pose.lift shouldBe (0f plusOrMinus 0.01f)
        pose.squash shouldBe (0f plusOrMinus 0.01f)
        pose.dim shouldBe (0f plusOrMinus 0.01f)
        pose.zoom shouldBe (1f plusOrMinus 0.01f)
        pose.topAlpha.coerceIn(0f, 1f) shouldBe 1f
        pose.shift.getDistance() shouldBe (0f plusOrMinus 0.1f)
        (pose.topShift - Offset.Zero).getDistance() shouldBe (0f plusOrMinus 0.1f)
        pose.sheets shouldBe emptyList()
        (pose.flying == null) shouldBe true
        if (pose.sign != null) pose.signAlpha.coerceIn(0f, 1f) shouldBe (0f plusOrMinus 0.02f)
    }

    private companion object {
        const val STEP = 1 / 60f
    }
}
