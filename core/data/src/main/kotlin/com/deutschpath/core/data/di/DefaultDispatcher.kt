package com.deutschpath.core.data.di

import javax.inject.Qualifier

/** The dispatcher for CPU work such as decoding lessons. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher
