// Copyright 2023-2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the license.txt file included.

package org.citra.citra_emu.utils

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import org.citra.citra_emu.CitraApplication
import org.citra.citra_emu.NativeLibrary
import org.citra.citra_emu.utils.PermissionsHandler.hasWriteAccess

/**
 * A service that spawns its own thread in order to copy several binary and shader files
 * from the Citra APK to the external file system.
 */
object DirectoryInitialization {
    private const val SYS_DIR_VERSION = "sysDirectoryVersion"

    @Volatile
    private var directoryState: DirectoryInitializationState? = null
    var userPath: String? = null
    val internalUserPath: String
        get() = CitraApplication.appContext.filesDir.canonicalPath
    private val isCitraDirectoryInitializationRunning = AtomicBoolean(false)

    val context: Context get() = CitraApplication.appContext

    @JvmStatic
    fun start(): DirectoryInitializationState? {
        if (!isCitraDirectoryInitializationRunning.compareAndSet(false, true)) {
            return null
        }

        try {
            if (directoryState != DirectoryInitializationState.CITRA_DIRECTORIES_INITIALIZED) {
                directoryState = if (setCitraUserDirectory() && initializeUserDirectory()) {
                    try {
                        NativeLibrary.createLogFile()
                        NativeLibrary.logUserDirectory(userPath.orEmpty())
                        NativeLibrary.createConfigFile()
                        GpuDriverHelper.initializeDriverParameters()
                        DirectoryInitializationState.CITRA_DIRECTORIES_INITIALIZED
                    } catch (e: Exception) {
                        Log.error("[DirectoryInitialization] Failed to initialize native user directory: ${e.message}")
                        DirectoryInitializationState.CANT_FIND_EXTERNAL_STORAGE
                    }
                } else {
                    DirectoryInitializationState.CANT_FIND_EXTERNAL_STORAGE
                }
            }
            return directoryState
        } finally {
            isCitraDirectoryInitializationRunning.set(false)
        }
    }

    private fun initializeUserDirectory(): Boolean {
        val selectedUri = try {
            Uri.parse(userPath.orEmpty())
        } catch (e: Exception) {
            Log.error("[DirectoryInitialization] Invalid user directory URI: ${e.message}")
            Uri.EMPTY
        }

        try {
            if (selectedUri == Uri.EMPTY) {
                throw IOException("Selected user directory URI is empty")
            }
            CitraApplication.documentsTree.setRoot(selectedUri)
            if (!DekuiAndroidSetup.installDefaults(context, selectedUri)) {
                throw IOException("Could not install user directory defaults")
            }
            return true
        } catch (e: Exception) {
            Log.error("[DirectoryInitialization] Falling back to internal storage: ${e.message}")
        }

        val fallbackUri = useInternalStorage()
        return try {
            CitraApplication.documentsTree.setRoot(fallbackUri)
            if (!DekuiAndroidSetup.installDefaults(context, fallbackUri)) {
                throw IOException("Could not install defaults in internal storage")
            }
            true
        } catch (e: Exception) {
            Log.error("[DirectoryInitialization] Internal storage initialization failed: ${e.message}")
            false
        }
    }

    private fun useInternalStorage(): Uri {
        val internalDirectory = CitraApplication.appContext.filesDir
        val uri = Uri.fromFile(internalDirectory)
        PermissionsHandler.setCitraDirectory(uri.toString())
        userPath = uri.toString()
        android.util.Log.w(
            "DirectoryInitialization",
            "Using internal user directory: ${internalDirectory.absolutePath}"
        )
        return uri
    }

    private fun deleteDirectoryRecursively(file: File) {
        if (file.isDirectory) {
            val files = file.listFiles() ?: return
            for (child in files) {
                deleteDirectoryRecursively(child)
            }
        }
        file.delete()
    }

    @JvmStatic
    fun areCitraDirectoriesReady(): Boolean =
        directoryState == DirectoryInitializationState.CITRA_DIRECTORIES_INITIALIZED

    fun resetCitraDirectoryState() {
        directoryState = null
        isCitraDirectoryInitializationRunning.compareAndSet(true, false)
    }

    val userDirectory: String?
        get() {
            checkNotNull(directoryState) {
                "DirectoryInitialization has to run at least once!"
            }
            check(!isCitraDirectoryInitializationRunning.get()) {
                "DirectoryInitialization has to finish running first!"
            }
            return userPath
        }

    fun setCitraUserDirectory(): Boolean {
        try {
            val dataPath = PermissionsHandler.citraDirectory
            val usable = when {
                dataPath == Uri.EMPTY || dataPath.toString().isBlank() -> false
                dataPath.scheme == "file" -> PermissionsHandler.hasWriteAccess(context)
                dataPath.scheme == "content" -> hasWriteAccess(context)
                else -> false
            }
            if (usable) {
                userPath = dataPath.toString()
                android.util.Log.d("[Azahar Frontend]", "[DirectoryInitialization] User Dir: $userPath")
            } else {
                useInternalStorage()
            }
        } catch (e: Exception) {
            Log.error("[DirectoryInitialization] Cannot use selected user directory: ${e.message}")
            useInternalStorage()
        }
        true
    }

    private fun copyAsset(asset: String, output: File, overwrite: Boolean, context: Context) {
        Log.debug("[DirectoryInitialization] Copying File $asset to $output")
        try {
            if (!output.exists() || overwrite) {
                val inputStream = context.assets.open(asset)
                val outputStream = FileOutputStream(output)
                copyFile(inputStream, outputStream)
                inputStream.close()
                outputStream.close()
            }
        } catch (e: IOException) {
            Log.error("[DirectoryInitialization] Failed to copy asset file: $asset" + e.message)
        }
    }

    private fun copyAssetFolder(
        assetFolder: String,
        outputFolder: File,
        overwrite: Boolean,
        context: Context
    ) {
        Log.debug("[DirectoryInitialization] Copying Folder $assetFolder to $outputFolder")
        try {
            var createdFolder = false
            val assetsList = context.assets.list(assetFolder) ?: return
            for (file in assetsList) {
                if (!createdFolder) {
                    outputFolder.mkdir()
                    createdFolder = true
                }
                copyAssetFolder(
                    assetFolder + File.separator + file,
                    File(outputFolder, file),
                    overwrite,
                    context
                )
                copyAsset(
                    assetFolder + File.separator + file,
                    File(outputFolder, file),
                    overwrite,
                    context
                )
            }
        } catch (e: IOException) {
            Log.error(
                "[DirectoryInitialization] Failed to copy asset folder: $assetFolder" +
                    e.message
            )
        }
    }

    @Throws(IOException::class)
    private fun copyFile(inputStream: InputStream, outputStream: OutputStream) {
        val buffer = ByteArray(1024)
        var read: Int
        while (inputStream.read(buffer).also { read = it } != -1) {
            outputStream.write(buffer, 0, read)
        }
    }

    enum class DirectoryInitializationState {
        CITRA_DIRECTORIES_INITIALIZED,
        EXTERNAL_STORAGE_PERMISSION_NEEDED,
        CANT_FIND_EXTERNAL_STORAGE
    }
}
