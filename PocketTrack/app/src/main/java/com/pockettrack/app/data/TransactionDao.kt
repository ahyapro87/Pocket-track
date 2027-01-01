package com.pockettrack.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FinanceTransaction>>

    @Insert
    suspend fun insert(transaction: FinanceTransaction)

    @Query("SELECT COUNT(*) FROM transactions WHERE amount = :amount AND paymentMethod = :paymentMethod AND title = :title AND createdAt BETWEEN :fromTime AND :toTime")
    suspend fun countMatching(amount: Long, paymentMethod: String, title: String, fromTime: Long, toTime: Long): Int

    @Delete
    suspend fun delete(transaction: FinanceTransaction)
}