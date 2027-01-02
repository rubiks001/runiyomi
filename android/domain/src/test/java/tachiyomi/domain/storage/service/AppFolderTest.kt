package tachiyomi.domain.storage.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.storage.FolderAccess
import tachiyomi.core.common.storage.FolderProvider
import java.io.File

class AppFolderTest {

    @TempDir
    lateinit var documents: File

    private val folder get() = File(documents, "Runiyomi")
    private val preferences by lazy { StoragePreferences(provider(FolderAccess.OWN_FILES), InMemoryPreferenceStore()) }
    private val chosen get() = preferences.baseStorageDirectory.takeIf { it.isSet() }?.get()

    private fun provider(access: FolderAccess) = object : FolderProvider {
        override fun directory() = folder
        override fun uri(folder: File) = folder.toURI().toString()
        override fun access() = access
    }

    private fun appFolder(access: FolderAccess = FolderAccess.OWN_FILES) = AppFolder(provider(access), preferences)

    @Test
    fun `looking changes nothing`() {
        appFolder().look() shouldBe AppFolder.Places(default = folder, before = null)
        folder.exists() shouldBe false
        chosen shouldBe null
    }

    @Test
    fun `the default folder is made when it's used`() {
        appFolder().use(folder) shouldBe true
        folder.isDirectory shouldBe true
        chosen shouldBe folder.toURI().toString()
    }

    @Test
    fun `a folder from before is offered next to a new one when its files can't be seen`() {
        folder.mkdirs()
        File(documents, "Runiyomi 2").mkdirs()
        appFolder().look() shouldBe AppFolder.Places(default = File(documents, "Runiyomi 3"), before = folder)
    }

    @Test
    fun `a folder from before is the default again when everything in it can be seen`() {
        folder.mkdirs()
        appFolder(FolderAccess.ALL_FILES).look() shouldBe AppFolder.Places(default = folder, before = null)
    }

    @Test
    fun `the default folder that is in use isn't one from before`() {
        appFolder().use(folder)
        appFolder().look() shouldBe AppFolder.Places(default = folder, before = null)
    }

    @Test
    fun `older phones have to allow it first`() {
        appFolder(FolderAccess.NOT_ALLOWED).isAllowed() shouldBe false
        appFolder(FolderAccess.OWN_FILES).isAllowed() shouldBe true
        appFolder(FolderAccess.ALL_FILES).isAllowed() shouldBe true
    }

    @Test
    fun `nothing is chosen when the folder can't be made`() {
        folder.writeText("a file in its place")
        appFolder().use(folder) shouldBe false
        chosen shouldBe null
    }

    @Test
    fun `only a folder the app made itself can hide files`() {
        val own = appFolder()
        own.hidesFiles("file:///storage/emulated/0/Documents/Runiyomi") shouldBe true
        own.hidesFiles("content://chosen") shouldBe false
        appFolder(FolderAccess.ALL_FILES).hidesFiles("file:///storage/emulated/0/Documents/Runiyomi") shouldBe false
    }
}
