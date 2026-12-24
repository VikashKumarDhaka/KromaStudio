package com.example.engine

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoOutputGeometryTest {
    @Test fun maxEdgeNeverUpscalesOrDistorts() {
        assertEquals(2048 to 1536, PhotoOutputGeometry.fitWithin(4000, 3000, 2048))
        assertEquals(1536 to 2048, PhotoOutputGeometry.fitWithin(3000, 4000, 2048))
        assertEquals(100 to 200, PhotoOutputGeometry.fitWithin(100, 200, 2048))
        assertEquals(1 to 1024, PhotoOutputGeometry.fitWithin(1, 8000, 1024))
    }

    @Test fun decoderSamplingRetainsEnoughPixelsForRequestedMaximum() {
        assertEquals(2, PhotoOutputGeometry.sampleSize(4000, 3000, 1500))
        assertEquals(1, PhotoOutputGeometry.sampleSize(4000, 3000, 4096))
        assertEquals(8, PhotoOutputGeometry.sampleSize(8192, 6144, 1024))
    }

    @Test fun allEightExifOrientationsAreHandled() {
        val expected = mapOf(
            ExifInterface.ORIENTATION_NORMAL to (false to 0),
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL to (true to 0),
            ExifInterface.ORIENTATION_ROTATE_180 to (false to 180),
            ExifInterface.ORIENTATION_FLIP_VERTICAL to (true to 180),
            ExifInterface.ORIENTATION_TRANSPOSE to (true to 270),
            ExifInterface.ORIENTATION_ROTATE_90 to (false to 90),
            ExifInterface.ORIENTATION_TRANSVERSE to (true to 90),
            ExifInterface.ORIENTATION_ROTATE_270 to (false to 270)
        )
        expected.forEach { (tag, transform) -> assertEquals(transform, PhotoOutputGeometry.exifTransform(tag)) }
    }
}
