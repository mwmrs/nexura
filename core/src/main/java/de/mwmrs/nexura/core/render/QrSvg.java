package de.mwmrs.nexura.core.render;

import io.nayuki.qrcodegen.QrCode;
import io.quarkus.qute.RawString;

/**
 * QR code as inline SVG (for the TOTP setup), built from the module matrix only: no text from the
 * input reaches the markup, no {@code style} attributes (CSP), colours as presentation attributes.
 */
public final class QrSvg {

    private static final int BORDER = 4;

    private QrSvg() {
    }

    public static RawString of(String text) {
        QrCode qr = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int size = qr.size + BORDER * 2;
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (qr.getModule(x, y)) {
                    path.append('M').append(x + BORDER).append(',').append(y + BORDER).append("h1v1h-1z");
                }
            }
        }
        return new RawString("<svg xmlns=\"http://www.w3.org/2000/svg\" class=\"nx-qr\" viewBox=\"0 0 " + size + " "
                + size + "\" role=\"img\" aria-label=\"QR-Code für die Authenticator-App\" shape-rendering=\"crispEdges\">"
                + "<rect width=\"" + size + "\" height=\"" + size + "\" fill=\"#ffffff\"/>"
                + "<path d=\"" + path + "\" fill=\"#000000\"/></svg>");
    }
}
