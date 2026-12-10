package cz.kotu.gamearena

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import cz.kotu.gamearena.model.FirebaseUid

@Entity(
    tableName = "users",
    indices = [Index(value = ["usernameLower"], unique = true)],
)
@TypeConverters(FirebaseUidTypeConverter::class)
data class User(
    @PrimaryKey val firebaseUid: FirebaseUid,
    val username: String,
    val usernameLower: String,
    val email: String? = null,
    val pictureUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE usernameLower = :usernameLower LIMIT 1")
    suspend fun findByUsernameLower(usernameLower: String): User?

    @Query("SELECT * FROM users WHERE firebaseUid = :firebaseUid LIMIT 1")
    suspend fun findByFirebaseUid(firebaseUid: FirebaseUid): User?

    @Query("SELECT * FROM users WHERE firebaseUid IN (:firebaseUids)")
    suspend fun findByFirebaseUids(firebaseUids: List<FirebaseUid>): List<User>

    @Query("SELECT * FROM users ORDER BY usernameLower")
    suspend fun listUsers(): List<User>

    @Query("SELECT * FROM users WHERE usernameLower IN (:usernamesLower)")
    suspend fun findByUsernamesLower(usernamesLower: List<String>): List<User>

    @Query("UPDATE users SET pictureUrl = :pictureUrl WHERE firebaseUid = :firebaseUid")
    suspend fun updatePictureUrl(firebaseUid: FirebaseUid, pictureUrl: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: User)
}

class FirebaseUidTypeConverter {
    @TypeConverter
    fun fromFirebaseUid(uid: FirebaseUid): String = uid.value

    @TypeConverter
    fun toFirebaseUid(value: String): FirebaseUid = FirebaseUid(value)
}
