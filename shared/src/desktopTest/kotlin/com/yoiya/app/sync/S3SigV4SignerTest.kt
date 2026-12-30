package com.yoiya.app.sync

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class S3SigV4SignerTest {

    @Test
    fun testSigV4CanonicalRequestAndDeterministicSignature() {
        val ts = Instant.parse("2013-05-24T00:00:00Z")
        val signed1 = S3SigV4Signer.sign(
            method = "GET",
            host = "examplebucket.s3.amazonaws.com",
            rawPath = "/test.txt",
            queryParams = mapOf("list-type" to "2", "prefix" to "yoiya-sync/"),
            accessKey = "AKIAIOSFODNN7EXAMPLE",
            secretKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
            region = "us-east-1",
            timestamp = ts
        )
        val signed2 = S3SigV4Signer.sign(
            method = "GET",
            host = "examplebucket.s3.amazonaws.com",
            rawPath = "/test.txt",
            queryParams = mapOf("prefix" to "yoiya-sync/", "list-type" to "2"),
            accessKey = "AKIAIOSFODNN7EXAMPLE",
            secretKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
            region = "us-east-1",
            timestamp = ts
        )
        assertEquals(signed1.authorization, signed2.authorization, "Query param ordering must be deterministic")
        assertTrue(signed1.authorization.startsWith("AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request"))
        assertTrue(signed1.canonicalRequest.contains("list-type=2&prefix=yoiya-sync%2F"))
        assertEquals("20130524T000000Z", signed1.amzDate)
    }

    @Test
    fun testListObjectsV2XmlParsingWithPagination() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
              <Name>my-r2-bucket</Name>
              <Prefix>yoiya-sync/projects/</Prefix>
              <IsTruncated>true</IsTruncated>
              <NextContinuationToken>tok-page-2</NextContinuationToken>
              <Contents>
                <Key>yoiya-sync/projects/song_1.json</Key>
                <Size>2048</Size>
                <ETag>"abc123def456"</ETag>
              </Contents>
              <Contents>
                <Key>yoiya-sync/projects/</Key>
                <Size>0</Size>
              </Contents>
              <CommonPrefixes>
                <Prefix>yoiya-sync/projects/sub/</Prefix>
              </CommonPrefixes>
            </ListBucketResult>
        """.trimIndent()
        val (entries, nextToken) = S3AssetStore.parseListObjectsV2Xml(xml, "yoiya-sync/projects/", "projects")
        assertEquals("tok-page-2", nextToken)
        assertEquals(2, entries.size)
        val file = entries.first { !it.isFolder }
        assertEquals("song_1.json", file.name)
        assertEquals("projects/song_1.json", file.id)
        assertEquals(2048L, file.sizeBytes)
        assertEquals("abc123def456", file.etag)
        val folder = entries.first { it.isFolder }
        assertEquals("sub", folder.name)
    }
}
