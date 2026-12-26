package com.zzu.zhizai.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.TodoItem

@Database(
    entities = [
        TodoItem::class,
        CampusNews::class,
        CourseSessionEntity::class,
        PeriodEntity::class,
        EnergyReadingEntity::class,
        CardTransactionEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao
    abstract fun campusNewsDao(): CampusNewsDao
    abstract fun courseSessionDao(): CourseSessionDao
    abstract fun periodDao(): PeriodDao
    abstract fun energyReadingDao(): EnergyReadingDao
    abstract fun cardTransactionDao(): CardTransactionDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `course_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `semesterId` INTEGER NOT NULL,
                        `courseCode` TEXT NOT NULL,
                        `courseName` TEXT NOT NULL,
                        `credits` REAL NOT NULL,
                        `teacherName` TEXT NOT NULL,
                        `location` TEXT NOT NULL,
                        `campusText` TEXT NOT NULL,
                        `dayOfWeek` INTEGER NOT NULL,
                        `startSection` INTEGER NOT NULL,
                        `endSection` INTEGER NOT NULL,
                        `weekIndex` INTEGER NOT NULL,
                        `date` TEXT,
                        `startTime` TEXT,
                        `endTime` TEXT,
                        `experiment` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_course_sessions_semesterId_weekIndex_dayOfWeek` ON `course_sessions` (`semesterId`, `weekIndex`, `dayOfWeek`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_course_sessions_semesterId_date` ON `course_sessions` (`semesterId`, `date`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `course_periods` (
                        `indexNo` INTEGER PRIMARY KEY NOT NULL,
                        `nameZh` TEXT NOT NULL,
                        `startTime` INTEGER NOT NULL,
                        `endTime` INTEGER NOT NULL,
                        `dayPart` TEXT NOT NULL,
                        `segmentIndex` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `energy_readings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `roomId` TEXT NOT NULL,
                        `meterType` TEXT NOT NULL,
                        `remainingKwh` REAL NOT NULL,
                        `ts` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_energy_readings_roomId_ts` ON `energy_readings` (`roomId`, `ts`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `card_transactions` (
                        `journo` TEXT PRIMARY KEY NOT NULL,
                        `summary` TEXT NOT NULL,
                        `merchantName` TEXT NOT NULL,
                        `dateText` TEXT NOT NULL,
                        `ts` INTEGER NOT NULL,
                        `amount` REAL NOT NULL,
                        `isRefund` INTEGER NOT NULL,
                        `fetchedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_card_transactions_ts` ON `card_transactions` (`ts`)",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `todos` ADD COLUMN `externalId` TEXT")
                db.execSQL("ALTER TABLE `todos` ADD COLUMN `externalProjectId` TEXT")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "zhizai_zzu.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
