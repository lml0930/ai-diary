package com.example.firstcc.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.firstcc.data.local.dao.DiaryEntryDao
import com.example.firstcc.data.local.entity.DiaryEntryEntity

@Database(
    entities = [DiaryEntryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun diaryEntryDao(): DiaryEntryDao
}
