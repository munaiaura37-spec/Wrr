package com.example.data.api

import android.util.Log
import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {
    private const val TAG = "RetrofitClient"

    val supabaseUrl: String by lazy {
        try {
            val url = BuildConfig.SUPABASE_URL
            if (url.isNullOrEmpty() || url == "https://jfwrwwyrwrxnhbyzwiqg.supabase.co") {
                Log.e(TAG, "SUPABASE_URL is empty or default placeholder! Please register in AI Studio Secrets panel.")
                "https://myorgxqtmnxfuhkrwxga.supabase.co" // Fallback project configured by default
            } else if (!url.endsWith("/")) {
                "$url/"
            } else {
                url
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read SUPABASE_URL from BuildConfig", e)
            "https://myorgxqtmnxfuhkrwxga.supabase.co/"
        }
    }

    val supabaseAnonKey: String by lazy {
        try {
            val key = BuildConfig.SUPABASE_ANON_KEY
            if (key.isNullOrEmpty() || key == "SUPABASE_eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Impmd3J3d3lyd3J4bmhieXp3aXFnIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODI0MjkyNzAsImV4cCI6MjA5ODAwNTI3MH0.gAYXSo-prNdHPoFwlfc-tolSKtIp_WKVK3AD3xRYLe4") {
                Log.e(TAG, "SUPABASE_ANON_KEY is empty! Using provided default fallback.")
                "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im15b3JneHF0bW54ZnVoa3J3eGdhIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODE5NTgxODIsImV4cCI6MjA5NzUzNDE4Mn0.QntfBv367eKy-qmEUggXn_94fw1ocYtafT0o7xhPwlI"
            } else {
                key
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read SUPABASE_ANON_KEY from BuildConfig", e)
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im15b3JneHF0bW54ZnVoa3J3eGdhIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODE5NTgxODIsImV4cCI6MjA5NzUzNDE4Mn0.QntfBv367eKy-qmEUggXn_94fw1ocYtafT0o7xhPwlI"
        }
    }

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient by lazy {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }

        OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                // Append standard Supabase Headers
                val requestBuilder = originalRequest.newBuilder()
                    .header("apikey", supabaseAnonKey)
                    .header("Content-Type", "application/json")
                
                // If there's no auth, supply the Anon key as standard Bearer request
                if (originalRequest.header("Authorization") == null) {
                    requestBuilder.header("Authorization", "Bearer $supabaseAnonKey")
                }
                
                chain.proceed(requestBuilder.build())
            }
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val apiService: ApiService by lazy {
        Log.d(TAG, "Initializing Retrofit on endpoint: $supabaseUrl")
        Retrofit.Builder()
            .baseUrl(supabaseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(ApiService::class.java)
    }
}
