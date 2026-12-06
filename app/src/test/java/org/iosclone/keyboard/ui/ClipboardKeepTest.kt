package org.iosclone.keyboard.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.iosclone.keyboard.clipboard.ClipboardDatabase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Clips stay until you delete them (it used to keep only the newest 50). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClipboardKeepTest {
    @Test fun clipsAreNotDeletedByThemselves() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = ClipboardDatabase(ctx)
        repeat(80) { db.addClip("clip $it") }
        assertEquals(80, db.getAllClips().size)
        db.clearAll()
        assertEquals(0, db.getAllClips().size)
    }
}
