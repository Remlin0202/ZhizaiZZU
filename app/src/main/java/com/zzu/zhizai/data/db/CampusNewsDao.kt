package com.zzu.zhizai.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.zzu.zhizai.data.model.CampusNews
import kotlinx.coroutines.flow.Flow

@Dao
interface CampusNewsDao {
    @Query("SELECT * FROM campus_news ORDER BY publishDate DESC, matchScore DESC")
    fun getAllNewsFlow(): Flow<List<CampusNews>>

    @Query("SELECT * FROM campus_news WHERE (:tag IS NULL OR tag = :tag) ORDER BY publishDate DESC, matchScore DESC")
    suspend fun getNewsByTag(tag: String?): List<CampusNews>

    @Query("SELECT * FROM campus_news")
    suspend fun getAllOnce(): List<CampusNews>

    @Query("SELECT * FROM campus_news WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CampusNews?

    @Query("UPDATE campus_news SET aiSummary = :summary WHERE id = :id")
    suspend fun updateAiSummary(id: String, summary: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(newsList: List<CampusNews>)

    @Query("DELETE FROM campus_news WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM campus_news")
    suspend fun clearAll()
}
