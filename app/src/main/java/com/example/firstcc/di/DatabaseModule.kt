package com.example.firstcc.di

import android.content.Context
import androidx.room.Room
import com.example.firstcc.data.local.AppDatabase
import com.example.firstcc.data.local.dao.DiaryEntryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "diary_db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideDiaryEntryDao(db: AppDatabase): DiaryEntryDao = db.diaryEntryDao()
}
