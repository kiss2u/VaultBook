package androidx.camera.core;

import android.graphics.Rect;

import java.nio.ByteBuffer;

/**
 * VaultBook 1.0.34 stub — NOT real CameraX.
 *
 * Load-time placeholder only: the vendored zxing-cpp classes.jar contains
 * BarcodeReader.read(ImageProxy), which references these types in its signature.
 * VaultBook never calls that overload (it feeds 8-bit luminance planes straight
 * into readYBuffer), but the stub keeps class verification from seeing an
 * unresolved type on devices where the method is never invoked anyway.
 * No CameraX code is used, bundled or linked at runtime.
 */
public interface ImageProxy {
    int getFormat();

    Rect getCropRect();

    ImageInfo getImageInfo();

    PlaneProxy[] getPlanes();

    /** Only the accessors BarcodeReader.read(ImageProxy) touches. */
    interface PlaneProxy {
        ByteBuffer getBuffer();

        int getRowStride();

        int getPixelStride();
    }
}
