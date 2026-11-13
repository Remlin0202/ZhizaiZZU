package com.zzu.zhizai.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "course_sessions",
    indices = [
        Index(value = ["semesterId", "weekIndex", "dayOfWeek"]),
        Index(value = ["semesterId", "date"]),
    ],
)
data class CourseSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val semesterId: Int,
    val courseCode: String,
    val courseName: String,
    val credits: Double,
    val teacherName: String,
    val location: String,
    val campusText: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weekIndex: Int,
    val date: String?,
    val startTime: String?,
    val endTime: String?,
    val experiment: Boolean = false,
)

@Entity(tableName = "course_periods")
data class PeriodEntity(
    @PrimaryKey val indexNo: Int,
    val nameZh: String,
    val startTime: Int,
    val endTime: Int,
    val dayPart: String,
    val segmentIndex: Int,
)

@Entity(
    tableName = "energy_readings",
    indices = [Index(value = ["roomId", "ts"])],
)
data class EnergyReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val roomId: String,
    val meterType: String,
    val remainingKwh: Double,
    val ts: Long,
)

@Entity(
    tableName = "card_transactions",
    indices = [Index(value = ["ts"])],
)
data class CardTransactionEntity(
    @PrimaryKey val journo: String,
    val summary: String,
    val merchantName: String,
    val dateText: String,
    val ts: Long,
    val amount: Double,
    val isRefund: Boolean,
    val fetchedAt: Long,
)

@Dao
interface CourseSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CourseSessionEntity>)

    @Query("DELETE FROM course_sessions WHERE semesterId = :semesterId")
    suspend fun deleteBySemester(semesterId: Int)

    @Transaction
    suspend fun replaceSemester(semesterId: Int, items: List<CourseSessionEntity>) {
        deleteBySemester(semesterId)
        if (items.isNotEmpty()) insertAll(items)
    }

    @Query("SELECT * FROM course_sessions WHERE semesterId = :semesterId ORDER BY weekIndex, dayOfWeek, startSection")
    suspend fun bySemester(semesterId: Int): List<CourseSessionEntity>

    @Query("SELECT * FROM course_sessions WHERE semesterId = :semesterId ORDER BY weekIndex, dayOfWeek, startSection")
    fun observeBySemester(semesterId: Int): Flow<List<CourseSessionEntity>>

    @Query("SELECT DISTINCT weekIndex FROM course_sessions WHERE semesterId = :semesterId AND weekIndex > 0 ORDER BY weekIndex")
    suspend fun weekIndices(semesterId: Int): List<Int>

    @Query("SELECT COUNT(*) FROM course_sessions WHERE semesterId = :semesterId")
    suspend fun countBySemester(semesterId: Int): Int

    @Query("DELETE FROM course_sessions")
    suspend fun clearAll()
}

@Dao
interface PeriodDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PeriodEntity>)

    @Query("SELECT * FROM course_periods ORDER BY indexNo ASC")
    suspend fun all(): List<PeriodEntity>

    @Query("DELETE FROM course_periods")
    suspend fun clearAll()
}

@Dao
interface EnergyReadingDao {
    @Insert
    suspend fun insert(item: EnergyReadingEntity): Long

    @Query("SELECT * FROM energy_readings WHERE roomId = :roomId ORDER BY ts DESC LIMIT 1")
    suspend fun latestForRoom(roomId: String): EnergyReadingEntity?

    @Query("SELECT * FROM energy_readings WHERE roomId = :roomId AND ts >= :since ORDER BY ts ASC")
    suspend fun samplesSince(roomId: String, since: Long): List<EnergyReadingEntity>

    @Query("DELETE FROM energy_readings")
    suspend fun clearAll()
}

@Dao
interface CardTransactionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CardTransactionEntity>)

    @Query("SELECT * FROM card_transactions ORDER BY ts DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<CardTransactionEntity>>

    @Query("SELECT * FROM card_transactions ORDER BY ts DESC LIMIT :limit")
    suspend fun recent(limit: Int = 50): List<CardTransactionEntity>

    @Query("DELETE FROM card_transactions")
    suspend fun clearAll()
}
