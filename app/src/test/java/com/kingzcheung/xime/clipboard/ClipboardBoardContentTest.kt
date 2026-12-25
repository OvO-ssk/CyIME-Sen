package com.kingzcheung.xime.clipboard

import org.junit.Assert.*
import org.junit.Test

class ClipboardBoardContentTest {
    private fun text(id: Long, timestamp: Long = id) = ClipboardCard.Text(
        ClipboardItem(id, "记录 $id", timestamp = timestamp),
    )

    @Test fun hundredPinsCollapseToOneRowWithoutRemovingTheLatestCopies() {
        val fixed = (1L..100L).map { text(it) }
        val recent = listOf(text(102), text(101))
        val cards = fixed + recent
        val pins = fixed.mapTo(mutableSetOf()) { it.key }

        val content = clipboardBoardContent(cards, pins, pinsExpanded = false)

        assertEquals(100, content.pinnedCount)
        assertEquals(fixed.take(1), content.pinned)
        assertEquals(recent, content.recent)
        assertEquals(listOf("text:1", "text:102", "text:101"), content.visible.map { it.key })
        assertEquals("Presentation must not mutate stored history", 102, cards.size)
    }

    @Test fun oneRecordPerRowPutsRecentPicturesInOneRowWhereTheNewestWas() {
        fun image(n: Int) = ClipboardCard.Image(ClipboardImage("content://media/external/images/media/$n", "image/png", n.toLong()))
        val recent = listOf(text(9), image(8), text(7), image(6), text(5))
        val strip = clipboardImageStrip(recent)
        assertEquals(listOf(text(9)), strip.before)
        assertEquals(listOf(image(8), image(6)), strip.images)
        assertEquals(listOf(text(7), text(5)), strip.after)
        // Keyboard focus walks the records in the order shown.
        assertEquals(listOf(text(9), image(8), image(6), text(7), text(5)), strip.ordered)
        assertEquals(ClipboardImageStrip(listOf(text(2), text(1)), emptyList(), emptyList()),
            clipboardImageStrip(listOf(text(2), text(1))))
    }

    @Test fun pinsAreNotFoldedWhenNothingUnpinnedIsBelow() {
        // Reported case: a category whose four records are all pinned showed only one row.
        val fixed = (1L..4L).map { text(it) }
        val pins = fixed.mapTo(mutableSetOf()) { it.key }

        val content = clipboardBoardContent(fixed, pins, pinsExpanded = false)

        assertEquals(fixed, content.pinned)
        assertFalse("no fold toggle without unpinned records", content.pinsCollapsible)
        val withRecent = clipboardBoardContent(fixed + text(5), pins, pinsExpanded = false)
        assertEquals(fixed.take(1), withRecent.pinned)
        assertTrue(withRecent.pinsCollapsible)
    }

    @Test fun expandingAndCollapsingPreserveAllIdentitiesAndOrdering() {
        val image = ClipboardCard.Image(ClipboardImage("content://image/pinned", "image/png", 10))
        val cards = listOf(image, text(2), text(3), text(100))
        val pins = cards.take(3).mapTo(mutableSetOf()) { it.key }

        val collapsed = clipboardBoardContent(cards, pins, pinsExpanded = false)
        val expanded = clipboardBoardContent(cards, pins, pinsExpanded = true)
        val collapsedAgain = clipboardBoardContent(cards, pins, pinsExpanded = false)

        assertEquals(cards, expanded.visible)
        assertSame(image, expanded.pinned.first())
        assertEquals(collapsed, collapsedAgain)
        assertEquals(listOf(text(100)), expanded.recent)
    }

    @Test fun currentCategoryHasItsOwnPinnedCountAndRecentHistory() {
        val image = ClipboardImage("content://image/pinned", "image/png", 3)
        val text = listOf(ClipboardItem(1, "固定文字", timestamp = 1), ClipboardItem(2, "https://example.com", timestamp = 5))
        val pins = setOf("text:1", "image:${image.uri}")

        val images = clipboardBoardContent(clipboardCards(text, listOf(image), ClipboardFilter.IMAGE, pins), pins, false)
        assertEquals(1, images.pinnedCount)
        assertEquals(listOf("image:${image.uri}"), images.visible.map { it.key })
        assertTrue(images.recent.isEmpty())

        val links = clipboardBoardContent(clipboardCards(text, listOf(image), ClipboardFilter.LINK, pins), pins, false)
        assertEquals(0, links.pinnedCount)
        assertEquals(listOf("text:2"), links.visible.map { it.key })
    }

    @Test fun keyboardNavigationUsesOnlyTheCollapsedProjection() {
        val cards = (1L..100L).map { text(it) } + text(101)
        val pins = cards.take(100).mapTo(mutableSetOf()) { it.key }
        val keys = clipboardBoardContent(cards, pins, false).visible.map { it.key }
        assertEquals(listOf("text:1", "text:101"), keys)

        assertEquals("text:101", nextClipboardKey(keys, "text:2", ClipboardNavigation.RIGHT, 2, emptyList()))
        assertEquals("text:101", nextClipboardKey(keys, "text:1", ClipboardNavigation.DOWN, 2, emptyList()))
        assertEquals("text:101", nextClipboardKey(keys, "text:101", ClipboardNavigation.RIGHT, 2, emptyList()))
        assertEquals("text:1", nextClipboardKey(keys, "text:101", ClipboardNavigation.UP, 2, emptyList()))
    }

    @Test fun pinPreviewLeavesMostOfTheViewportForRecentCopiesAtEveryHeight() {
        for (height in listOf(0f, 90f, 156f, 296f, 1000f)) {
            val preview = clipboardPinnedPreviewHeight(height)
            assertTrue("Pinned preview cannot exceed 35% at $height", preview <= height * .35f)
            assertTrue("Tablet preview has a readable upper bound", preview <= 112f)
            assertTrue(preview >= 0f)
        }
        assertEquals(0f, clipboardPinnedPreviewHeight(-24f), 0f)
    }

    /** 用户 11-17：「全部」只放最新几张没固定的图片，文字和固定的图片都在。 */
    @Test fun allShowsOnlyTheNewestUnfixedPictures() {
        fun image(n: Int) = ClipboardCard.Image(ClipboardImage("content://media/external/images/media/$n", "image/png", n.toLong()))
        val pinnedImage = image(1)
        val cards = clipboardCards(listOf(text(10).item, text(3).item),
            (1..9).map { image(it).item }, ClipboardFilter.ALL, setOf(pinnedImage.key))
        val pins = setOf(pinnedImage.key)
        val shown = withRecentImageCount(cards, pins, 4)
        assertEquals(listOf(pinnedImage, text(10), image(9), image(8), image(7), image(6), text(3)), shown)
        // 不限 keeps them all.
        assertEquals(cards, withRecentImageCount(cards, pins, 0))
    }

    /** 用户 11-19：连拍几张照片，截图不能被全挤掉；4 张时 3 张照片 + 1 张截图。 */
    @Test fun eachPictureSourceKeepsItsNewestOne() {
        fun shot(n: Int) = ClipboardImage("content://media/external/images/media/$n", "image/png", n.toLong(),
            ScreenshotImageSource.SCREENSHOT_LABEL)
        fun photo(n: Int) = ClipboardImage("content://media/external/images/media/$n", "image/jpeg", n.toLong(),
            ScreenshotImageSource.PHOTO_LABEL)
        fun copied(n: Int) = ClipboardImage("content://cyime/clip/$n", "image/png", n.toLong(), source = "x", sha256 = "h$n")
        fun shown(images: List<ClipboardImage>, count: Int) = withRecentImageCount(
            clipboardCards(emptyList(), images, ClipboardFilter.ALL, emptySet()), emptySet(), count)
            .map { (it as ClipboardCard.Image).item.timestamp.toInt() }

        // Screenshots 1..3, then a burst of photos 10..15: the newest screenshot stays, photos fill the rest.
        val burst = (1..3).map { shot(it) } + (10..15).map { photo(it) }
        assertEquals(listOf(15, 14, 13, 3), shown(burst, 4))
        assertEquals(listOf(15, 3), shown(burst, 2))
        // A copied picture is never pushed out either; with two places the copy and the screenshot win.
        val all = burst + copied(5)
        assertEquals(listOf(15, 14, 5, 3), shown(all, 4))
        assertEquals(listOf(5, 3), shown(all, 2))
        // Only one source: simply the newest ones, as before.
        assertEquals(listOf(15, 14, 13, 12), shown((10..15).map { photo(it) }, 4))
        // A pasted screenshot copied into history counts as copied, not as a screenshot.
        assertEquals(ClipboardImageKind.COPIED, shot(1).copy(source = "content://media/external/images/media/1", sha256 = "h").kind)
    }
}
