package com.devforge.ide.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Metadata only; project source files stay on the filesystem. Bump [version] with an
 * explicit Migration (schemas are exported to core/database/schemas).
 */
@Database(entities = [ProjectEntity::class, EditorTabEntity::class], version = 1)
abstract class DevForgeDatabase : RoomDatabase() {
    abstract fun projects(): ProjectDao
    abstract fun editorTabs(): EditorTabDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): DevForgeDatabase =
        Room.databaseBuilder(context, DevForgeDatabase::class.java, "devforge.db").build()

    @Provides
    fun projectDao(database: DevForgeDatabase): ProjectDao = database.projects()

    @Provides
    fun editorTabDao(database: DevForgeDatabase): EditorTabDao = database.editorTabs()
}
