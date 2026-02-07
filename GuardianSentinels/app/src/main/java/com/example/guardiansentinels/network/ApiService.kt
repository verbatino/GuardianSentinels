package com.example.guardiansentinels.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

data class TokenRequestBody(val token: String)

interface ApiService {
    @POST("register-token")
    suspend fun sendToken(@Body body: TokenRequestBody): Response<Void>
}
