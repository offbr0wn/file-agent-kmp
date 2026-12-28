package dev.fileagent.fs

import com.hierynomus.msdtyp.FileTime
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import kotlin.test.Test
import kotlin.test.assertEquals

class NasEntryTest {
    /** The library only makes these from a NAS's answer, so its constructor is opened here. */
    private fun line(name: String, written: Long, changed: Long): FileIdBothDirectoryInformation {
        val make = FileIdBothDirectoryInformation::class.java.declaredConstructors.single().apply { isAccessible = true }
        fun at(millis: Long) = FileTime.ofEpochMillis(millis)
        return make.newInstance(0L, 0L, name, at(1_000), at(2_000), at(written), at(changed), 7L, 8L, 0L, 0L, "", 1L)
            as FileIdBothDirectoryInformation
    }

    @Test
    fun aRenamedFileKeepsItsOwnDate() {
        val entry = nasEntry("Photos", line("beach.jpg", written = 1_500_000_000_000, changed = 1_766_000_000_000))

        assertEquals(FileEntry("Photos/beach.jpg", "beach.jpg", false, 7, 1_500_000_000_000), entry)
    }
}
