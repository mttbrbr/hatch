package app.hatch.core.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ServerEntity::class, KnownHostEntity::class, SshKeyEntity::class, SavedPasswordEntity::class, SnippetEntity::class],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
internal abstract class HatchDatabase : RoomDatabase() {
    abstract fun servers(): ServerDao
    abstract fun knownHosts(): KnownHostDao
    abstract fun secrets(): SecretDao
    abstract fun snippets(): SnippetDao

    companion object {
        fun create(context: Context): HatchDatabase =
            Room.databaseBuilder(context, HatchDatabase::class.java, "hatch.db").build()
    }
}
