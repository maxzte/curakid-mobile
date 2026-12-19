package com.misterio.core.data.util

import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.util.suspendRunCatching
import org.json.JSONException
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

suspend inline fun <reified T> safeApiCall(call: suspend () -> Response<T>): Result<T> {
    return suspendRunCatching {
        val response = call()
        val body = response.body()
        when {
            response.isSuccessful && body != null -> body
            response.isSuccessful && T::class == Unit::class -> {
                @Suppress("UNCHECKED_CAST")
                Unit as T
            }
            else -> throw mapToDomainError(response)
        }
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { error ->
            val domainError = when (error) {
                is DomainError -> error
                is UnknownHostException, is ConnectException -> DomainError.ServerUnreachableError(cause = error)
                is SocketTimeoutException -> DomainError.ServerUnreachableError(message = "Server response timed out", cause = error)
                is IOException -> DomainError.NetworkError(cause = error)
                else -> DomainError.UnknownError(cause = error)
            }
            Result.failure(domainError)
        }
    )
}

@PublishedApi
internal fun <T> mapToDomainError(response: Response<T>): DomainError {
    val code = response.code()
    val extractedMessage = extractErrorMessage(response)
    val message = extractedMessage ?: defaultHttpErrorMessage(code)
    val cause = Exception(extractedMessage ?: "HTTP $code")

    return when (code) {
        400 -> DomainError.BadRequestError(message, cause = cause)
        401 -> DomainError.AuthenticationError(message, cause = cause)
        403 -> DomainError.ForbiddenError(message, cause = cause)
        404 -> DomainError.NotFoundError(message, cause = cause)
        409 -> DomainError.ConflictError(message, cause = cause)
        429 -> DomainError.RateLimitError(message, cause = cause)
        in 500..599 -> DomainError.ServerError(message, cause = cause)
        else -> DomainError.UnknownError(message, cause = cause)
    }
}

private fun defaultHttpErrorMessage(code: Int): String = when (code) {
    400 -> "Bad request"
    401 -> "Session expired"
    403 -> "Access denied"
    404 -> "Resource not found"
    409 -> "Data conflict or resource already exists"
    429 -> "Too many requests. Please wait a moment"
    in 500..599 -> "Server error. Please try again later"
    else -> "HTTP $code"
}

private fun <T> extractErrorMessage(response: Response<T>): String? {
    val errorBodyStr = try {
        response.errorBody()?.string()
    } catch (_: IOException) {
        null
    } catch (_: IllegalStateException) {
        null
    } ?: return null

    return parseErrorBodyMessage(errorBodyStr)
}

private fun parseErrorBodyMessage(body: String): String? {
    return try {
        val json = org.json.JSONObject(body)
        listOf("message", "error", "detail").firstOrNull { json.has(it) }?.let { json.getString(it) }
    } catch (_: JSONException) {
        body.takeIf { it.isNotBlank() && it.length < 200 }
    }
}
