@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.room
import kotlin.reflect.KClass
annotation class Dao
annotation class Query(val value: String)
annotation class Insert(val onConflict: Int = 3)
object OnConflictStrategy { const val REPLACE = 1 }
annotation class Update
annotation class Index(vararg val value: String)
annotation class PrimaryKey(val autoGenerate: Boolean = false)
annotation class ForeignKey(val entity: KClass<*>, val parentColumns: Array<String>, val childColumns: Array<String>, val onDelete: Int = 1) {
    companion object { const val RESTRICT = 1 }
}
annotation class Entity(val tableName: String = "", val indices: Array<Index> = [], val foreignKeys: Array<ForeignKey> = [], val primaryKeys: Array<String> = [])
annotation class Database(val entities: Array<KClass<*>>, val version: Int, val exportSchema: Boolean = true)
annotation class TypeConverters(vararg val value: KClass<*>)
annotation class TypeConverter
abstract class RoomDatabase {
    open class Callback { open fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {} }
}
class RoomBuilder<T : RoomDatabase> {
    fun addMigrations(vararg m: androidx.room.migration.Migration): RoomBuilder<T> = this
    fun addCallback(c: RoomDatabase.Callback): RoomBuilder<T> = this
    fun build(): T = throw NotImplementedError()
}
object Room { fun <T : RoomDatabase> databaseBuilder(c: android.content.Context, k: Class<T>, name: String): RoomBuilder<T> = RoomBuilder() }
suspend fun <T> RoomDatabase.withTransaction(block: suspend () -> T): T = block()
