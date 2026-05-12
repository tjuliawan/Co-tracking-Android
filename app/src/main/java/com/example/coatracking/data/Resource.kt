package com.example.coatracking.data

/**
 * Wrapper hasil operasi I/O agar mudah dipakai di Activity/ViewModel.
 */
sealed class Resource<out T> {
    data class Success<T>(val data: T) : Resource<T>()
    data class Error(
        val message: String,
        val code: Int? = null,
        val fieldErrors: Map<String, List<String>>? = null
    ) : Resource<Nothing>()
}
