package com.wy.openx.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RoleDao {
    @Query("SELECT * FROM roles ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAll(): Flow<List<RoleEntity>>

    @Query("SELECT * FROM roles ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllOnce(): List<RoleEntity>

    @Query("SELECT * FROM roles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RoleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(role: RoleEntity)

    @Query("DELETE FROM roles WHERE id = :id")
    suspend fun deleteById(id: String)

    /** 备份恢复「覆盖」模式用：清空整表（调用方负责先处理旧头像文件）。 */
    @Query("DELETE FROM roles")
    suspend fun clearAll()

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM roles")
    suspend fun getMaxSortOrder(): Int
}
