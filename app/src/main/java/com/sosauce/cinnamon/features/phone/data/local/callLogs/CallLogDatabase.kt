package com.sosauce.cinnamon.features.phone.data.local.callLogs

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [CallLogDetailsEntity::class, RecordingLinkEntity::class],
    version = 2
)
abstract class CallLogDatabase : RoomDatabase() {
    abstract val dao: CallLogDetailsDao
}

// Recordings tied to calls by hand
val MIGRATION_1_2_CALL_LOGS = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `RecordingLinkEntity` (`recordingUri` TEXT NOT NULL, " +
                    "`callStartMillis` INTEGER NOT NULL, `number` TEXT NOT NULL, PRIMARY KEY(`recordingUri`))"
        )
    }
}
