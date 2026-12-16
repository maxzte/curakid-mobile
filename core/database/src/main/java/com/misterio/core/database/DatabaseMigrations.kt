package com.misterio.core.database

import androidx.room.migration.Migration

/**
 * Registry of explicit Room schema migrations starting from AppDatabase version 4.
 * Every schema bump (> 4) MUST add a corresponding Migration(N, N + 1) here so release
 * builds never crash on upgrade.
 */
object DatabaseMigrations {
    val ALL: Array<Migration> = emptyArray()
}
