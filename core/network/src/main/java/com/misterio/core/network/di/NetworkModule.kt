package com.misterio.core.network.di

import com.misterio.core.network.AuthInterceptor
import com.misterio.core.network.CertificatePinnerFactory
import com.misterio.core.network.TokenAuthenticator
import com.misterio.core.network.api.AiApi
import com.misterio.core.network.api.AssessmentApi
import com.misterio.core.network.api.AuthApi
import com.misterio.core.network.api.ChatApi
import com.misterio.core.network.api.ChildApi
import com.misterio.core.network.api.EventApi
import com.misterio.core.network.api.MeasurementApi
import com.misterio.core.network.api.DevelopmentApi
import com.misterio.core.network.api.LegalDocumentApi
import com.misterio.core.network.api.UserApi
import com.misterio.core.network.serialization.NetworkJson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.CertificatePinner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Qualifier
import javax.inject.Singleton

import com.misterio.core.network.BuildConfig
import com.misterio.core.network.api.NotificationApi

const val BASE_URL = BuildConfig.BASE_URL

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SseClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {


    @Provides
    @Singleton
    fun provideHttpLoggingInterceptor(): HttpLoggingInterceptor {
        return HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
    }

    @Provides
    @Singleton
    fun provideCertificatePinner(): CertificatePinner? =
        CertificatePinnerFactory.create(BASE_URL, BuildConfig.API_CERT_PINS)

    @Provides
    @Singleton
    @Named("AuthClient")
    fun provideAuthOkHttpClient(
        loggingInterceptor: HttpLoggingInterceptor,
        certificatePinner: CertificatePinner?
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30L, TimeUnit.SECONDS)
            .writeTimeout(30L, TimeUnit.SECONDS)
            .readTimeout(30L, TimeUnit.SECONDS)
            .addInterceptor(loggingInterceptor)
            .apply { certificatePinner?.let(::certificatePinner) }
            .build()
    }

    @Provides
    @Singleton
    fun provideAuthApi(@Named("AuthClient") okHttpClient: OkHttpClient): AuthApi {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(NetworkJson.json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AuthApi::class.java)
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        loggingInterceptor: HttpLoggingInterceptor,
        authInterceptor: AuthInterceptor,
        tokenAuthenticator: TokenAuthenticator,
        certificatePinner: CertificatePinner?
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30L, TimeUnit.SECONDS)
            .writeTimeout(30L, TimeUnit.SECONDS)
            .readTimeout(30L, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(loggingInterceptor)
            .addInterceptor(authInterceptor)
            .authenticator(tokenAuthenticator)
            .apply { certificatePinner?.let(::certificatePinner) }
            .build()
    }

    @Provides
    @Singleton
    @SseClient
    fun provideSseOkHttpClient(
        baseClient: OkHttpClient
    ): OkHttpClient = baseClient.newBuilder()
        .apply {
            // Remove full BODY logging interceptor to prevent buffering of SSE stream
            interceptors().removeAll { it is HttpLoggingInterceptor }
            if (BuildConfig.DEBUG) {
                addInterceptor(HttpLoggingInterceptor().apply {
                    redactHeader("Authorization")
                    level = HttpLoggingInterceptor.Level.HEADERS
                })
            }
        }
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(NetworkJson.json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    fun provideChildApi(retrofit: Retrofit): ChildApi {
        return retrofit.create(ChildApi::class.java)
    }

    @Provides
    @Singleton
    fun provideMeasurementApi(retrofit: Retrofit): MeasurementApi {
        return retrofit.create(MeasurementApi::class.java)
    }

    @Provides
    @Singleton
    fun provideAiApi(retrofit: Retrofit): AiApi {
        return retrofit.create(AiApi::class.java)
    }

    @Provides
    @Singleton
    fun provideAssessmentApi(retrofit: Retrofit): AssessmentApi {
        return retrofit.create(AssessmentApi::class.java)
    }

    @Provides
    @Singleton
    fun provideQuizApi(retrofit: Retrofit): DevelopmentApi {
        return retrofit.create(DevelopmentApi::class.java)
    }

    @Provides
    @Singleton
    fun provideEventApi(retrofit: Retrofit): EventApi {
        return retrofit.create(EventApi::class.java)
    }

    @Provides
    @Singleton
    fun provideLegalDocumentApi(retrofit: Retrofit): LegalDocumentApi {
        return retrofit.create(LegalDocumentApi::class.java)
    }

    @Provides
    @Singleton
    fun provideChatApi(retrofit: Retrofit): ChatApi {
        return retrofit.create(ChatApi::class.java)
    }

    @Provides
    @Singleton
    fun provideNotificationApi(retrofit: Retrofit): NotificationApi {
        return retrofit.create(NotificationApi::class.java)
    }

    @Provides
    @Singleton
    fun provideUserApi(retrofit: Retrofit): UserApi {
        return retrofit.create(UserApi::class.java)
    }

}
