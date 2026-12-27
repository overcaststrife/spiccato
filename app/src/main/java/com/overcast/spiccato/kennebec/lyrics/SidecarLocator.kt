package com.overcast.spiccato.kennebec.lyrics

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore

sealed interface SidecarResult {
    data class Found(val bytes: ByteArray) : SidecarResult
    data object NotFound : SidecarResult

    /** The user has not granted a folder containing this track, so a sidecar could exist unseen. */
    data object NoFolderAccess : SidecarResult
}

interface SidecarSource {
    /** Remembers a folder returned by the system picker. False if it isn't on local storage. */
    fun grantFolder(treeUri: Uri): Boolean
    fun find(trackUri: Uri): SidecarResult
}

/**
 * Finds `song.lrc` next to `song.mp3`.
 *
 * The audio permission doesn't cover `.lrc` files, so this goes through a folder the user picked.
 * Storage document ids are just `volume:path`, so the sidecar is addressed directly instead of
 * listing the folder, which is slow for large libraries.
 */
class SidecarLocator(private val resolver: ContentResolver) : SidecarSource {

    override fun grantFolder(treeUri: Uri): Boolean {
        if (treeUri.authority != STORAGE_AUTHORITY) return false
        return try {
            resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    override fun find(trackUri: Uri): SidecarResult {
        val file = audioFile(trackUri) ?: return SidecarResult.NotFound
        var covered = false
        for (permission in resolver.persistedUriPermissions) {
            val tree = permission.uri
            if (!permission.isReadPermission || tree.authority != STORAGE_AUTHORITY) continue
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            for (documentId in sidecarDocumentIds(treeId, file)) {
                covered = true
                val bytes = read(DocumentsContract.buildDocumentUriUsingTree(tree, documentId))
                if (bytes != null) return SidecarResult.Found(bytes)
            }
        }
        return if (covered) SidecarResult.NotFound else SidecarResult.NoFolderAccess
    }

    private fun audioFile(trackUri: Uri): AudioFile? {
        val columns = arrayOf(
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DISPLAY_NAME,
        )
        return resolver.query(trackUri, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            AudioFile(
                volume = cursor.getString(0) ?: return null,
                directory = cursor.getString(1).orEmpty(),
                name = cursor.getString(2) ?: return null,
            )
        }
    }

    private fun read(uri: Uri): ByteArray? = try {
        resolver.openInputStream(uri)?.use { it.readAtMost() }
    } catch (_: Exception) {
        // A missing document arrives as FileNotFound, IllegalArgument or Security, depending on the OS.
        null
    }

    private companion object {
        const val STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    }
}

internal data class AudioFile(val volume: String, val directory: String, val name: String)

/** Candidate document ids for the sidecar, or none if the track lies outside the granted tree. */
internal fun sidecarDocumentIds(treeDocumentId: String, file: AudioFile): List<String> {
    val root = treeDocumentId.substringBefore(':')
    // MediaStore says "external_primary" and "1a2b-3c4d" where documents say "primary" and "1A2B-3C4D".
    val volume = if (file.volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "primary" else file.volume
    if (!root.equals(volume, ignoreCase = true)) return emptyList()

    val grantedPath = treeDocumentId.substringAfter(':', "").trim('/')
    val directory = file.directory.trim('/')
    val inside = grantedPath.isEmpty() ||
        directory.equals(grantedPath, ignoreCase = true) ||
        directory.startsWith("$grantedPath/", ignoreCase = true)
    if (!inside) return emptyList()

    val baseName = file.name.substringBeforeLast('.')
    val prefix = if (directory.isEmpty()) "$root:" else "$root:$directory/"
    return listOf("$prefix$baseName.lrc", "$prefix$baseName.LRC")
}
