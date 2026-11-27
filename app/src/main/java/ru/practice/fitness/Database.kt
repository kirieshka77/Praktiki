package ru.practice.fitness

import android.content.Context
import androidx.room.*
import java.util.Date
import kotlinx.coroutines.flow.Flow

@Entity(tableName="trainers")
data class Trainer(@PrimaryKey(autoGenerate=true) val id: Long = 0, val name: String, val level: String)

@Entity(tableName="workouts", foreignKeys=[ForeignKey(entity=Trainer::class,
    parentColumns=["id"],childColumns=["trainerId"],onDelete=ForeignKey.CASCADE)],
    indices=[Index(value=["trainerId","durationMin"])])
data class Workout(@PrimaryKey(autoGenerate=true) val id: Long = 0, val trainerId: Long,
    val title: String, val date: Date, val durationMin: Int)

data class Schedule(val trainer: String, val title: String, val durationMin: Int)
class Dates {
    @TypeConverter fun encode(date: Date): Long = date.time
    @TypeConverter fun decode(epoch: Long): Date = Date(epoch)
}
interface BaseDao<T> {
    @Insert suspend fun insert(row: T): Long
    @Insert suspend fun insertAll(rows: List<T>)
    @Update suspend fun update(row: T): Int
    @Delete suspend fun delete(row: T): Int
}
@Dao interface TrainerDao : BaseDao<Trainer> {
    @Query("SELECT * FROM trainers ORDER BY id") suspend fun all(): List<Trainer>
    @Query("SELECT * FROM trainers WHERE id=:id") suspend fun byId(id: Long): Trainer?
    @Query("DELETE FROM trainers") suspend fun clear()
}
@Dao interface WorkoutDao : BaseDao<Workout> {
    @Query("SELECT * FROM workouts ORDER BY id") suspend fun all(): List<Workout>
    @Query("SELECT * FROM workouts WHERE id=:id") suspend fun byId(id: Long): Workout?
    @Query("SELECT * FROM workouts WHERE trainerId=:trainer AND durationMin>:minutes ORDER BY durationMin,id")
    suspend fun longer(trainer: Long, minutes: Int): List<Workout>
    @Query("SELECT COALESCE(SUM(durationMin),0) FROM workouts WHERE trainerId=:trainer")
    suspend fun total(trainer: Long): Long
    @Query("SELECT t.name AS trainer,w.title,w.durationMin FROM trainers t JOIN workouts w ON w.trainerId=t.id WHERE t.id=:trainer ORDER BY w.id")
    suspend fun schedule(trainer: Long): List<Schedule>
    @Query("SELECT COUNT(*) FROM workouts WHERE trainerId=:trainer")
    fun count(trainer: Long): Flow<Int>
}
@Database(entities=[Trainer::class,Workout::class],version=1,exportSchema=true)
@TypeConverters(Dates::class)
abstract class FitnessDb : RoomDatabase() {
    abstract fun trainers(): TrainerDao
    abstract fun workouts(): WorkoutDao
    companion object {
        @Volatile private var instance: FitnessDb? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext,FitnessDb::class.java,"fitness.db")
                .build().also { instance = it }
        }
    }
}
