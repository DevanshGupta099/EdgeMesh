package com.edgemesh.app

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform