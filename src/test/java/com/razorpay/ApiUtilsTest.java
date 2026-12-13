package com.razorpay;

import java.io.File;

import org.json.JSONObject;
import org.junit.Test;

import okhttp3.RequestBody;
import okio.Buffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ApiUtilsTest {

    @Test
    public void getMediaTypeDetectsKnownExtensions() {
        assertEquals("image/jpeg", ApiUtils.getMediaType("photo.jpg"));
        assertEquals("image/jpeg", ApiUtils.getMediaType("photo.jpeg"));
        assertEquals("image/jpeg", ApiUtils.getMediaType("photo.JFIF"));
        assertEquals("image/png", ApiUtils.getMediaType("photo.png"));
        assertEquals("image/png", ApiUtils.getMediaType("photo.PNG"));
        assertEquals("application/pdf", ApiUtils.getMediaType("statement.pdf"));
    }

    @Test
    public void getMediaTypeFallsBackForUnknownOrMissingExtension() {
        assertEquals("application/pdf", ApiUtils.getMediaType("no-extension"));
        assertEquals("application/pdf", ApiUtils.getMediaType("archive.zip"));
        assertEquals("application/pdf", ApiUtils.getMediaType("trailing."));
    }

    @Test
    public void fileRequestBodyAttachesFileOnceWithDetectedType() throws Exception {
        File tempFile = File.createTempFile("sample", ".png");
        tempFile.deleteOnExit();

        JSONObject request = new JSONObject();
        request.put("file", tempFile.getAbsolutePath());
        request.put("purpose", "dispute_evidence");

        RequestBody body = ApiUtils.fileRequestBody(request);
        Buffer buffer = new Buffer();
        body.writeTo(buffer);
        String multipart = buffer.readUtf8();

        assertTrue(multipart.contains("Content-Type: image/png"));
        assertEquals(1, countOccurrences(multipart, "name=\"file\""));
        assertTrue(multipart.contains("name=\"purpose\""));
        assertTrue(multipart.contains("dispute_evidence"));
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int index = 0;
        while ((index = haystack.indexOf(needle, index)) != -1) {
            count++;
            index += needle.length();
        }
        return count;
    }
}
