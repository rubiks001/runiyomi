package runiyomi.saved

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PageEditTest {

    private infix fun CropArea.shouldBeAbout(other: CropArea) {
        left shouldBe (other.left plusOrMinus 0.0001f)
        top shouldBe (other.top plusOrMinus 0.0001f)
        right shouldBe (other.right plusOrMinus 0.0001f)
        bottom shouldBe (other.bottom plusOrMinus 0.0001f)
    }

    // 100 wide, 200 high, keeping the top left quarter
    private val corner = PageEdit(crop = CropArea(0f, 0f, 0.5f, 0.5f))

    @Test
    fun `turning keeps the same part of the image`() {
        // The top left corner goes to the top right when the image turns right
        corner.turnRight().crop shouldBeAbout CropArea(0.5f, 0f, 1f, 0.5f)
        corner.turnLeft().crop shouldBeAbout CropArea(0f, 0.5f, 0.5f, 1f)

        var edit = corner
        repeat(4) {
            edit.toPixels(100, 200) shouldBe PixelArea(0, 0, 50, 100)
            edit = edit.turnRight()
        }
        edit.quarterTurns shouldBe 0
        edit.crop shouldBeAbout corner.crop
    }

    @Test
    fun `an uneven crop of a turned image finds the right pixels`() {
        // Seen after a turn to the right, the left tenth is the bottom tenth of the stored image
        PageEdit(quarterTurns = 1, crop = CropArea(0f, 0f, 0.1f, 1f))
            .toPixels(100, 200) shouldBe PixelArea(0, 180, 100, 20)
        PageEdit(quarterTurns = 3, crop = CropArea(0f, 0f, 0.1f, 1f))
            .toPixels(100, 200) shouldBe PixelArea(0, 0, 100, 20)
        PageEdit(quarterTurns = 2, crop = CropArea(0f, 0f, 0.1f, 1f))
            .toPixels(100, 200) shouldBe PixelArea(90, 0, 10, 200)
    }

    @Test
    fun `the pixels are always inside the image`() {
        PageEdit().toPixels(1, 1) shouldBe PixelArea(0, 0, 1, 1)
        PageEdit(crop = CropArea(0.999f, 0.999f, 1f, 1f)).toPixels(10, 10) shouldBe PixelArea(9, 9, 1, 1)
        PageEdit().toPixels(801, 15000) shouldBe PixelArea(0, 0, 801, 15000)
    }

    @Test
    fun `nothing changed until it is turned or cropped`() {
        PageEdit().isUnchanged shouldBe true
        PageEdit().turnRight().isUnchanged shouldBe false
        corner.isUnchanged shouldBe false
        PageEdit().turnRight().turnLeft().isUnchanged shouldBe true
    }

    @Test
    fun `dragging stays inside the image and keeps a smallest size`() {
        val all = CropArea()
        all.drag(CropHandle.LEFT, 0.2f, 0.9f, 0.1f, 0.1f) shouldBeAbout CropArea(0.2f, 0f, 1f, 1f)
        all.drag(CropHandle.LEFT, -5f, 0f, 0.1f, 0.1f) shouldBeAbout all
        all.drag(CropHandle.LEFT, 5f, 0f, 0.1f, 0.1f) shouldBeAbout CropArea(0.9f, 0f, 1f, 1f)
        all.drag(CropHandle.BOTTOM_RIGHT, -5f, -5f, 0.1f, 0.2f) shouldBeAbout CropArea(0f, 0f, 0.1f, 0.2f)

        val middle = CropArea(0.25f, 0.25f, 0.75f, 0.75f)
        middle.drag(CropHandle.ALL, 5f, -0.1f, 0.1f, 0.1f) shouldBeAbout CropArea(0.5f, 0.15f, 1f, 0.65f)
    }

    @Test
    fun `a finger holds the nearest corner, edge or the whole area`() {
        val image = IntSize(1000, 1000)
        val crop = CropArea(0.2f, 0.2f, 0.8f, 0.8f)
        handleAt(Offset(210f, 190f), crop, image, 50f) shouldBe CropHandle.TOP_LEFT
        handleAt(Offset(790f, 810f), crop, image, 50f) shouldBe CropHandle.BOTTOM_RIGHT
        handleAt(Offset(500f, 820f), crop, image, 50f) shouldBe CropHandle.BOTTOM
        handleAt(Offset(500f, 500f), crop, image, 50f) shouldBe CropHandle.ALL
        handleAt(Offset(50f, 500f), crop, image, 50f) shouldBe null
        // Every place in a tiny area still holds something
        handleAt(Offset(505f, 505f), CropArea(0.5f, 0.5f, 0.51f, 0.51f), image, 50f) shouldBe CropHandle.TOP_LEFT
    }

    @Test
    fun `the preview keeps its shape`() {
        fit(100, 200, 1000, 1000) shouldBe IntSize(500, 1000)
        fit(800, 15000, 1000, 1500) shouldBe IntSize(80, 1500)
        fit(4000, 1000, 1000, 1000) shouldBe IntSize(1000, 250)
    }
}
