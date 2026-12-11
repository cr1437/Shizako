package moe.shizuku.manager.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageErrorTest {

    @Test
    fun parsesServerCodesAndBinderFailures() {
        assertEquals(StorageError.NO_SPACE, StorageError.parse("storage:no_space:no space left on device"))
        assertEquals(StorageError.DENIED, StorageError.parse("storage:denied:Permission denied"))
        assertEquals(StorageError.NOT_FOUND, StorageError.parse("storage:not_found:cannot list /sdcard/x"))
        assertEquals(StorageError.CANCELLED, StorageError.parse("storage:cancelled:tar cancelled"))
        assertEquals(StorageError.NO_SERVICE, StorageError.parse("binder haven't been received"))
        assertEquals(StorageError.DENIED, StorageError.parse("Permission Denial: storage.tarDirectory"))
        assertEquals(StorageError.UNKNOWN, StorageError.parse("something else"))
        assertEquals(StorageError.UNKNOWN, StorageError.parse(null))
    }
}
