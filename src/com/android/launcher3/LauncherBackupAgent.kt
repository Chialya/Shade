package com.android.launcher3

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.os.ParcelFileDescriptor
import com.android.launcher3.logging.FileLog
import com.android.launcher3.provider.RestoreDbTask

class LauncherBackupAgent : BackupAgent() {

    override fun onCreate() {
        super.onCreate()
        // Set the log dir as LauncherAppState is not initialized during restore.
        FileLog.setDir(filesDir)
    }

    override fun onRestore(
        data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?
    ) {
        // Doesn't do incremental backup/restore
    }

    override fun onBackup(
        oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?
    ) {
        // Doesn't do incremental backup/restore
    }

    override fun onRestoreFinished() {
        RestoreDbTask.setPending(this, true)
    }
}
