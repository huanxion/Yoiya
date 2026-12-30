package com.yoiya.app.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebDavXmlParserTest {

    @Test
    fun testParsePropfindAcrossNamespacesAndJapaneseNames() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:href>/dav/yoiya-sync/projects/</d:href>
                <d:propstat>
                  <d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/dav/yoiya-sync/projects/%E5%8D%83%E6%9C%AC%E6%A1%9C.json</d:href>
                <d:propstat>
                  <d:prop>
                    <d:getcontentlength>4096</d:getcontentlength>
                    <d:getetag>"deadbeef01"</d:getetag>
                    <d:resourcetype/>
                  </d:prop>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/dav/yoiya-sync/projects/sub/</d:href>
                <d:propstat>
                  <d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop>
                </d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()

        val list = WebDavAssetStore.parsePropfindXml(xml, "/dav/yoiya-sync/projects/", "projects")
        assertEquals(2, list.size)

        val file = list.first { it.name == "千本桜.json" }
        assertFalse(file.isFolder)
        assertEquals("projects/千本桜.json", file.id)
        assertEquals(4096L, file.sizeBytes)
        assertEquals("deadbeef01", file.etag)

        val folder = list.first { it.name == "sub" }
        assertTrue(folder.isFolder)
    }

    @Test
    fun testParsePropfindDefaultNamespaceAndUppercasePrefix() {
        val xml = """
            <?xml version="1.0"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>https://dav.example.com/dav/yoiya-sync/dictionaries/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>https://dav.example.com/dav/yoiya-sync/dictionaries/dict_1.yydict.zip</D:href>
                <D:propstat><D:prop><D:getcontentlength>102400</D:getcontentlength><D:resourcetype/></D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()
        val list = WebDavAssetStore.parsePropfindXml(xml, "/dav/yoiya-sync/dictionaries/", "dictionaries")
        assertEquals(1, list.size)
        assertEquals("dict_1.yydict.zip", list[0].name)
        assertEquals(102400L, list[0].sizeBytes)
    }
}
