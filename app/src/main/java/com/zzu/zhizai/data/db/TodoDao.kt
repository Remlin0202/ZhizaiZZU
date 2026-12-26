package com.zzu.zhizai.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.zzu.zhizai.data.model.TodoItem
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos ORDER BY isCompleted ASC, createdAt DESC")
    fun getAllTodosFlow(): Flow<List<TodoItem>>

    @Query("SELECT * FROM todos ORDER BY isCompleted ASC, createdAt DESC")
    suspend fun getAllTodos(): List<TodoItem>

    @Query("SELECT * FROM todos WHERE isCompleted = 0 ORDER BY createdAt DESC")
    suspend fun getActiveTodos(): List<TodoItem>

    @Query("SELECT * FROM todos WHERE externalId = :externalId LIMIT 1")
    suspend fun findByExternalId(externalId: String): TodoItem?

    @Query("SELECT * FROM todos WHERE isCompleted = 0 AND externalId IS NULL")
    suspend fun getUnsyncedActiveTodos(): List<TodoItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTodo(todo: TodoItem): Long

    @Update
    suspend fun updateTodo(todo: TodoItem)

    @Query("UPDATE todos SET isCompleted = 1 WHERE id = :id")
    suspend fun markCompleted(id: Long)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteTodo(id: Long)
}
