package com.example.firstcc.util

import android.database.Cursor

inline fun <T> Cursor.mapToList(block: Cursor.() -> T): List<T> {
    val result = mutableListOf<T>()
    while (moveToNext()) result.add(block())
    return result
}
