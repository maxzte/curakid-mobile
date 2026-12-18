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
    val errorBodyStr = try {
        response.errorBody()?.string()
    } catch (_: IOException) {
        null
    } catch (_: IllegalStateException) {
        null
    }
    val extractedMessage = errorBodyStr?.let { body ->
        try {
            val json = org.json.JSONObject(body)
            if (json.has("message")) json.getString("message")
            else if (json.has("error")) json.getString("error")
            else if (json.has("detail")) json.getString("detail")
            else null
        } catch (_: JSONException) {
            body.takeIf { it.isNotBlank() && it.length < 200 }
        }
    }

    val defaultMessage = extractedMessage ?: "HTTP ${response.code()}"
    val cause = Exception(defaultMessage)

    return when (response.code()) {
        400 -> DomainError.BadRequestError(extractedMessage ?: "Bad request", cause = cause)
        401 -> DomainError.AuthenticationError(extractedMessage ?: "Session expired", cause = cause)
        403 -> DomainError.ForbiddenError(extractedMessage ?: "Access denied", cause = cause)
        404 -> DomainError.NotFoundError(extractedMessage ?: "Resource not found", cause = cause)
        409 -> DomainError.ConflictError(extractedMessage ?: "Data conflict or resource already exists", cause = cause)
        429 -> DomainError.RateLimitError(extractedMessage ?: "Too many requests. Please wait a moment", cause = cause)
        in 500..599 -> DomainError.ServerError(extractedMessage ?: "Server error. Please try again later", cause = cause)
        else -> DomainError.UnknownError(extractedMessage ?: "HTTP ${response.code()}", cause = cause)
    }
}
