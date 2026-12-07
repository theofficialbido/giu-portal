package app.giuportal.core.data

import java.io.File
import java.io.IOException

/**
 * Writes [bytes] to a temporary file next to this one, then renames it over this file (as the vault does), so a
 * process killed mid-write leaves the old file whole instead of a truncated one.
 */
internal fun File.writeBytesAtomically(bytes: ByteArray) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeBytes(bytes)
    if (!tmp.renameTo(this)) {
        delete()
        if (!tmp.renameTo(this)) {
            tmp.delete()
            throw IOException("Could not write $name")
        }
    }
}
