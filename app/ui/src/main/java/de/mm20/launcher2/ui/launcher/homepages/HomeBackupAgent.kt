package de.mm20.launcher2.ui.launcher.homepages

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Android's backup. On a new phone, everything is restored. Where the launcher is already in use,
 * only the home pages are taken, and only offered as earlier ones: nothing that is there is replaced.
 */
class HomeBackupAgent : BackupAgent() {
    override fun onBackup(old: ParcelFileDescriptor?, data: BackupDataOutput?, new: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, version: Int, new: ParcelFileDescriptor?) = Unit

    /** Looked up once: the restored files must not count */
    private val isInUse by lazy { File(filesDir, HomeLayoutStore.FILE_NAME).exists() }

    override fun onRestoreFile(
        data: ParcelFileDescriptor, size: Long, destination: File?, type: Int, mode: Long, mtime: Long,
    ) {
        if (!isInUse) return super.onRestoreFile(data, size, destination, type, mode, mtime)
        val target = if (destination?.name == HomeLayoutStore.FILE_NAME) HomeLayoutHistory.newFile(filesDir, mtime * 1000) else null
        try {
            takeOut(FileInputStream(data.fileDescriptor), size, target)
        } catch (e: IOException) {
            Log.e("HomeLayout", "Home pages could not be taken from the backup", e)
        }
    }

    internal companion object {
        /** All [size] bytes have to be read, or the next file begins in the middle of this one */
        fun takeOut(from: java.io.InputStream, size: Long, target: File?) {
            val out = target?.outputStream()
            try {
                val buffer = ByteArray(32 * 1024)
                var left = size
                while (left > 0) {
                    val read = from.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (read <= 0) break
                    out?.write(buffer, 0, read)
                    left -= read
                }
            } finally {
                out?.close()
            }
        }
    }
}
