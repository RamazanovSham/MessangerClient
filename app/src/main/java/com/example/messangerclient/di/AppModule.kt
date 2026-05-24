package com.example.messangerclient.di

import com.example.messangerclient.data.auth.AuthRepository
import com.example.messangerclient.data.auth.FileAuthRepository
import com.example.messangerclient.data.auth.IoDispatcher
import com.example.messangerclient.data.message.FileMessageRepository
import com.example.messangerclient.data.message.MessageRepository
import com.example.messangerclient.data.network.MessengerApi
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindAuthRepository(repository: FileAuthRepository): AuthRepository

    @Binds
    @Singleton
    abstract fun bindMessageRepository(repository: FileMessageRepository): MessageRepository
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                },
            )
            .build()

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl("http://192.168.0.14:8080/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    fun provideMessengerApi(retrofit: Retrofit): MessengerApi =
        retrofit.create(MessengerApi::class.java)
}
