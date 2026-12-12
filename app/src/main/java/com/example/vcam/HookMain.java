                Camera.PictureCallback.class,
                Camera.PictureCallback.class,
                Camera.PictureCallback.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        hookJpegCallback(param.args[3]);
                    }
                }
        );

        XposedBridge.log("[JPEG-VCAM] Loaded for package: " + lpparam.packageName);
    }

    private void hookJpegCallback(Object callback) {
        if (callback == null) {
            return;
        }

        final Class<?> callbackClass = callback.getClass();

        // Avoid registering the same callback class more than once.
        if (!HOOKED_CALLBACKS.add(callbackClass)) {
            return;
        }

        try {
            XposedHelpers.findAndHookMethod(
                    callbackClass,
                    "onPictureTaken",
                    byte[].class,
                    Camera.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                byte[] jpegData = readAndValidateJpeg();

                                if (jpegData == null) {
                                    XposedBridge.log(
                                            "[JPEG-VCAM] Replacement JPEG unavailable; "
                                                    + "keeping original camera image."
                                    );
                                    return;
                                }

                                param.args[0] = jpegData;
                                XposedBridge.log(
                                        "[JPEG-VCAM] Replaced captured JPEG. Bytes: "
                                                + jpegData.length
                                );

                            } catch (Throwable error) {
                                XposedBridge.log(
                                        "[JPEG-VCAM] JPEG replacement error: " + error
                                );
                            }
                        }
                    }
            );
        } catch (Throwable error) {
            HOOKED_CALLBACKS.remove(callbackClass);
            XposedBridge.log(
                    "[JPEG-VCAM] Could not hook JPEG callback: " + error
            );
        }
    }

    /**
     * Reads the replacement JPEG without decoding or re-encoding it.
     * Checks JPEG SOI (FFD8) and EOI (FFD9) markers.
     */
    private byte[] readAndValidateJpeg() throws IOException {
        File jpegFile = new File(imageDirectory, JPEG_FILE_NAME);

        if (!jpegFile.isFile() || !jpegFile.canRead()) {
            XposedBridge.log(
                    "[JPEG-VCAM] JPEG file not found or unreadable: "
                            + jpegFile.getAbsolutePath()
            );
            return null;
        }

        if (jpegFile.length() < 4 || jpegFile.length() > Integer.MAX_VALUE) {
            XposedBridge.log("[JPEG-VCAM] Invalid JPEG file size.");
            return null;
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];

        try (FileInputStream input = new FileInputStream(jpegFile)) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }

        byte[] data = output.toByteArray();

        if (data.length < 4
                || (data[0] & 0xFF) != 0xFF
                || (data[1] & 0xFF) != 0xD8
                || (data[data.length - 2] & 0xFF) != 0xFF
                || (data[data.length - 1] & 0xFF) != 0xD9) {
            XposedBridge.log("[JPEG-VCAM] File does not contain valid JPEG markers.");
            return null;
        }

        return data;
    }
}
