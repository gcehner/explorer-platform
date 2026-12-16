package com.gregisoft.explorer.tour.photo;

import java.awt.color.ICC_Profile;
import java.nio.ByteBuffer;

final class SdrColor {
    // Limit this path to matrix RGB profiles with the standard sRGB transfer curve
    // (also used by Display P3). Other HEIF profiles need a verified rendering path.
    static boolean verifyIcc(ByteBuffer data) {
        if (data.remaining() > 1024 * 1024) return false;
        byte[] bytes = new byte[data.remaining()];
        data.get(bytes);
        try {
            ICC_Profile profile = ICC_Profile.getInstance(bytes);
            if (profile.getColorSpaceType() != java.awt.color.ColorSpace.TYPE_RGB
                    || profile.getData(ICC_Profile.icSigAToB0Tag) != null
                    || profile.getData(ICC_Profile.icSigAToB1Tag) != null
                    || profile.getData(ICC_Profile.icSigAToB2Tag) != null) return false;
            for (int tag : new int[]{ICC_Profile.icSigRedTRCTag, ICC_Profile.icSigGreenTRCTag, ICC_Profile.icSigBlueTRCTag}) {
                if (!isSrgbTransfer(profile.getData(tag))) return false;
            }
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static boolean isSrgbTransfer(byte[] tag) {
        if (tag == null || tag.length < 12) return false;
        var curve = ByteBuffer.wrap(tag);
        int type = curve.getInt();
        if (type == 0x63757276) { // curv
            int count = curve.getInt(8);
            if (count < 16 || count > (tag.length - 12) / 2) return false;
            for (int i = 0; i < count; i++) {
                double x = (double) i / (count - 1);
                double expected = x <= .04045 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4);
                double actual = Short.toUnsignedInt(curve.getShort(12 + 2 * i)) / 65535.0;
                if (Math.abs(actual - expected) > .005) return false;
            }
            return true;
        }
        if (type != 0x70617261 || tag.length < 32) return false; // para
        int function = Short.toUnsignedInt(curve.getShort(8));
        if (function != 3 && function != 4) return false;
        double[] expected = {2.4, 1 / 1.055, .055 / 1.055, 1 / 12.92, .04045};
        for (int i = 0; i < expected.length; i++) {
            if (Math.abs(curve.getInt(12 + 4 * i) / 65536.0 - expected[i]) > .002) return false;
        }
        return function == 3 || (tag.length >= 40 && curve.getInt(32) == 0 && curve.getInt(36) == 0);
    }
}
