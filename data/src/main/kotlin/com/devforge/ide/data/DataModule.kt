package com.devforge.ide.data

import com.devforge.ide.core.common.ApplicationScope
import com.devforge.ide.core.common.IoDispatcher
import com.devforge.ide.data.repository.DefaultEditorStateRepository
import com.devforge.ide.data.repository.DefaultProjectFilesRepository
import com.devforge.ide.data.repository.DefaultProjectRepository
import com.devforge.ide.domain.repository.EditorStateRepository
import com.devforge.ide.domain.repository.ProjectFilesRepository
import com.devforge.ide.domain.repository.ProjectRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
interface DataModule {
    @Binds
    fun projects(impl: DefaultProjectRepository): ProjectRepository

    @Binds
    fun projectFiles(impl: DefaultProjectFilesRepository): ProjectFilesRepository

    @Binds
    fun editorState(impl: DefaultEditorStateRepository): EditorStateRepository

    companion object {
        @Provides
        @IoDispatcher
        fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

        @Provides
        @Singleton
        @ApplicationScope
        fun applicationScope(): CoroutineScope =
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
