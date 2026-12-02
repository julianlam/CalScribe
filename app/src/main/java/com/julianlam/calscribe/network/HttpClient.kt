package com.julianlam.calscribe.network

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/**
 * Single shared OkHttp client for all network calls: one connection pool,
 * one dispatcher, one timeout policy. 60s read timeout because both LLM
 * calls and CalDAV requests routinely exceed OkHttp's 10s default.
 */
object HttpClient {
	val client: OkHttpClient = OkHttpClient.Builder()
		.connectTimeout(30, TimeUnit.SECONDS)
		.readTimeout(60, TimeUnit.SECONDS)
		.writeTimeout(60, TimeUnit.SECONDS)
		.build()
}
