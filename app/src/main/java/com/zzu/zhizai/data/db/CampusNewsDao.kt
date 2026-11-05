package com.zzu.zhizai.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.zzu.zhizai.data.model.CampusNews
import kotlinx.coroutines.flow.Flow

@Dao
interface CampusNewsDao {
    @Query("SELECT * FROM campus_news ORDER BY matchScore DESC, publishDate DESC")
    fun getAllNewsFlow(): Flow<List<CampusNews>>

    @Query("SELECT * FROM campus_news WHERE (:tag IS NULL OR tag = :tag) ORDER BY matchScore DESC")
    suspend fun getNewsByTag(tag: String?): List<CampusNews>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(newsList: List<CampusNews>)

    @Query("DELETE FROM campus_news")
    suspend fun clearAll()
}
