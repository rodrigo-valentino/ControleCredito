package com.controlecredito.domain.model

data class Person(
    val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val cpf: String? = null,
    val notes: String? = null,
    val isActive: Boolean = true
)
