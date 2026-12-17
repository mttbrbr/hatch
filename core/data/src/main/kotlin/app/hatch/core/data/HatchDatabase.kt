package app.hatch.core.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ServerEntity::class, KnownHostEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
internal abstract class HatchDatabase : RoomDatabase() {
    abstract fun servers(): ServerDao
    abstract fun knownHosts(): KnownHostDao

    companion object {
        fun create(context: Context): HatchDatabase =
            Room.databaseBuilder(context, HatchDatabase::class.java, "hatch.db").build()
    }
}
