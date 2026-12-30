package com.yoiya.app.sync

import com.google.gson.JsonObject
import java.io.File

interface SyncAssetStore {
    val scopeKey: String

    fun testConnection(): String

    fun ensureNamespace(name: String): String

    fun listChildren(namespaceId: String): List<AssetEntry>

    fun findAsset(namespaceId: String, name: String): AssetEntry? =
        listChildren(namespaceId).firstOrNull { !it.isFolder && it.name == name }

    fun putAsset(
        namespaceId: String,
        name: String,
        file: File,
        onProgress: ((Long, Long) -> Unit)? = null
    ): AssetEntry

    fun getAsset(
        assetId: String,
        destFile: File,
        onProgress: ((Long, Long) -> Unit)? = null
    )

    fun putJson(namespaceId: String, name: String, json: JsonObject): AssetEntry

    fun getJson(assetId: String): JsonObject?

    fun deleteAsset(assetId: String)

    fun verifyRemoteAsset(assetId: String, expectedMd5: String, expectedSize: Long): Boolean
}
