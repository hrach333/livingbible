package com.example.livingbible

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform