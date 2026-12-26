package com.devforge.ide.core.common

import javax.inject.Qualifier

/** Dispatcher for blocking disk and content-provider work. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** Scope for work that must outlive the screen that started it, such as saving. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
