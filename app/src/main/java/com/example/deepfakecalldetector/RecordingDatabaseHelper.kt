package com.example.deepfakecalldetector

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

object RecordingContract {
    object RecordingEntry {
        const val TABLE_NAME = "recordings"
        const val COLUMN_ID = "_id"
        const val COLUMN_FILE_PATH = "file_path"
        const val COLUMN_PHONE_NUMBER = "phone_number"
        const val COLUMN_TIMESTAMP = "timestamp"
        const val COLUMN_IS_DEEPFAKE = "is_deepfake"
        const val COLUMN_CONFIDENCE_SCORE = "confidence_score"
    }
}

class RecordingDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "recordings.db"
        private const val DATABASE_VERSION = 1
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createTableQuery = """
            CREATE TABLE ${RecordingContract.RecordingEntry.TABLE_NAME} (
                ${RecordingContract.RecordingEntry.COLUMN_ID} INTEGER PRIMARY KEY AUTOINCREMENT,
                ${RecordingContract.RecordingEntry.COLUMN_FILE_PATH} TEXT NOT NULL,
                ${RecordingContract.RecordingEntry.COLUMN_PHONE_NUMBER} TEXT NOT NULL,
                ${RecordingContract.RecordingEntry.COLUMN_TIMESTAMP} INTEGER NOT NULL,
                ${RecordingContract.RecordingEntry.COLUMN_IS_DEEPFAKE} INTEGER NOT NULL,
                ${RecordingContract.RecordingEntry.COLUMN_CONFIDENCE_SCORE} REAL NOT NULL
            )
        """.trimIndent()

        db.execSQL(createTableQuery)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS ${RecordingContract.RecordingEntry.TABLE_NAME}")
        onCreate(db)
    }
}
