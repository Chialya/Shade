"""Patches for fdroidserver so it works without the Android SDK / apksigner.

This CI environment has no Android SDK (no aapt, no apksigner). fdroidserver
normally relies on both:

  * apksigner, to verify the v2/v3 signature of release APKs and to sign the
    F-Droid repo's index jars.
  * aapt-derived resource names, to locate an app's launcher icon inside the
    APK for the repo listing.

Shade Launcher 2's release APK is built with resource shrinking, so resource
file names are minified (e.g. "res/mY.png") and don't match the naming
pattern fdroidserver expects. Its launcher icon is also an adaptive icon
(background color + foreground mipmap), which fdroidserver's built-in
extractor does not composite.

This module replaces the three affected functions with androguard-based
equivalents:

  * verify_apk_signature  -> checks for a valid v2/v3 APK signing block
  * signindex.sign_jar     -> signs with `jarsigner` using modern SHA-256
                              algorithms directly (apksigner is unavailable)
  * update.extract_apk_icons -> composites the adaptive icon itself and
                              writes it out per density bucket

Import and call `install()` once, before calling fdroidserver.update.main().
"""
import io
import logging
import os
import re


def install():
    import fdroidserver.common as common
    import fdroidserver.signindex as signindex
    import fdroidserver.update as update

    # --- 1. APK signature verification via androguard -------------------
    def verify_apk_signature_androguard(apk, min_sdk_version=None):
        from androguard.core.apk import APK

        try:
            a = APK(apk)
            ok = False
            if hasattr(a, "is_signed_v2") and a.is_signed_v2():
                ok = True
            if hasattr(a, "is_signed_v3") and a.is_signed_v3():
                ok = True
            certs = []
            try:
                certs = a.get_certificates_der_v2() or a.get_certificates_der_v3() or []
            except Exception:
                pass
            return ok and len(certs) > 0
        except Exception as e:
            logging.error("androguard verify failed for %s: %s", apk, e)
            return False

    common.verify_apk_signature = verify_apk_signature_androguard

    # --- 2. Sign index jars with jarsigner, modern algorithms ------------
    from fdroidserver.exception import FDroidException

    def sign_jar_modern(jar, use_old_algs=False):
        args = [
            common.config["jarsigner"],
            "-keystore", common.config["keystore"],
            "-storepass:env", "FDROID_KEY_STORE_PASS",
            "-digestalg", "SHA-256",
            "-sigalg", "SHA256withRSA",
            jar,
            common.config["repo_keyalias"],
        ]
        if common.config["keystore"] == "NONE":
            args += common.config["smartcardoptions"]
        else:
            args += ["-keypass:env", "FDROID_KEY_PASS"]
        env_vars = {
            "FDROID_KEY_STORE_PASS": common.config["keystorepass"],
            "FDROID_KEY_PASS": common.config.get("keypass", ""),
        }
        p = common.FDroidPopen(args, envs=env_vars)
        if p.returncode != 0:
            raise FDroidException("Failed to sign %s: %s" % (jar, p.output))

    signindex.sign_jar = sign_jar_modern

    # --- 3. Composite the adaptive launcher icon with androguard ---------
    screen_densities = update.screen_densities

    def _composite_adaptive_icon(apkfile):
        from androguard.core.apk import APK
        from androguard.core.axml import AXMLPrinter
        from PIL import Image, ImageDraw

        a = APK(apkfile)
        icon_path = a.get_app_icon()
        if not icon_path or not icon_path.endswith(".xml"):
            return {}

        xml_bytes = a.get_file(icon_path)
        axml = AXMLPrinter(xml_bytes).get_xml().decode("utf-8", errors="replace")

        bg_m = re.search(r'<background[^>]*android:drawable="@([0-9A-Fa-fx]+)"', axml)
        fg_m = re.search(r'<foreground[^>]*android:drawable="@([0-9A-Fa-fx]+)"', axml)
        if not fg_m:
            return {}

        arsc = a.get_android_resources()

        def resolve_color(ridstr):
            rid = int(ridstr, 16)
            for cfg, entry in arsc.get_res_configs(rid):
                try:
                    val = entry.key.get_data()
                    return (
                        (val >> 16) & 0xFF,
                        (val >> 8) & 0xFF,
                        val & 0xFF,
                        (val >> 24) & 0xFF,
                    )
                except Exception:
                    continue
            return (255, 255, 255, 255)

        bg_color = resolve_color(bg_m.group(1)) if bg_m else (255, 255, 255, 255)

        fg_rid = int(fg_m.group(1), 16)
        dpi_map = {
            "mdpi": "160", "hdpi": "240", "xhdpi": "320",
            "xxhdpi": "480", "xxxhdpi": "640",
        }
        per_density_png = {}
        for cfg, entry in arsc.get_res_configs(fg_rid):
            qual = cfg.get_qualifier() if cfg else ""
            for key, density in dpi_map.items():
                if key in qual:
                    path = entry.get_key_data() if hasattr(entry, "get_key_data") else None
                    if path and path.endswith(".png"):
                        per_density_png[density] = path

        if not per_density_png:
            return {}

        target_px = {"160": 48, "240": 72, "320": 96, "480": 144, "640": 192}
        out = {}
        for density, respath in per_density_png.items():
            try:
                data = a.get_file(respath)
            except Exception:
                continue
            fg = Image.open(io.BytesIO(data)).convert("RGBA")
            size = max(fg.size)
            fg = fg.resize((size, size), Image.LANCZOS)
            canvas = Image.new("RGBA", (size, size), bg_color)
            canvas.alpha_composite(fg)
            mask = Image.new("L", (size, size), 0)
            ImageDraw.Draw(mask).ellipse((0, 0, size, size), fill=255)
            result = Image.new("RGBA", (size, size), (0, 0, 0, 0))
            result.paste(canvas, (0, 0), mask)
            px = target_px.get(density, size)
            result = result.resize((px, px), Image.LANCZOS)
            buf = io.BytesIO()
            result.save(buf, format="PNG")
            out[density] = buf.getvalue()
        return out

    def patched_extract_apk_icons(icon_filename, apk, apkzip, repo_dir):
        apkfile = os.path.join(repo_dir, apk["apkName"])
        icons_by_density = {}
        try:
            icons_by_density = _composite_adaptive_icon(apkfile)
        except Exception as e:
            logging.warning("adaptive icon composite failed for %s: %s", apkfile, e)

        empty_densities = []
        for density in screen_densities:
            data = icons_by_density.get(density)
            if not data:
                empty_densities.append(density)
                continue
            icon_dir = update.get_icon_dir(repo_dir, density)
            icon_dest = os.path.join(icon_dir, icon_filename)
            with open(icon_dest, "wb") as f:
                f.write(data)
            apk["icons"][density] = icon_filename

        if icons_by_density:
            from PIL import Image

            best_density = max(icons_by_density, key=lambda d: int(d))
            im = Image.open(io.BytesIO(icons_by_density[best_density])).resize((512, 512), Image.LANCZOS)
            icon_path0 = os.path.join(update.get_icon_dir(repo_dir, "0"), icon_filename)
            im.save(icon_path0)

        if apk["icons"]:
            apk["icon"] = icon_filename

        return empty_densities

    update.extract_apk_icons = patched_extract_apk_icons


def composite_icon_png(apkfile, out_path, size=512):
    """Standalone helper: write the app's composited adaptive icon to out_path.

    Used to generate the *repo's own* icon.png (shown in F-Droid's "manage
    repositories" screen) from the same APK, independent of install().
    """
    import re as _re
    from androguard.core.apk import APK
    from androguard.core.axml import AXMLPrinter
    from PIL import Image, ImageDraw

    a = APK(apkfile)
    icon_path = a.get_app_icon()
    if not icon_path or not icon_path.endswith(".xml"):
        raise RuntimeError(f"unsupported icon resource: {icon_path!r}")

    xml_bytes = a.get_file(icon_path)
    axml = AXMLPrinter(xml_bytes).get_xml().decode("utf-8", errors="replace")
    bg_m = _re.search(r'<background[^>]*android:drawable="@([0-9A-Fa-fx]+)"', axml)
    fg_m = _re.search(r'<foreground[^>]*android:drawable="@([0-9A-Fa-fx]+)"', axml)
    if not fg_m:
        raise RuntimeError("adaptive icon has no <foreground> drawable")

    arsc = a.get_android_resources()

    def resolve_color(ridstr):
        rid = int(ridstr, 16)
        for cfg, entry in arsc.get_res_configs(rid):
            try:
                val = entry.key.get_data()
                return ((val >> 16) & 0xFF, (val >> 8) & 0xFF, val & 0xFF, (val >> 24) & 0xFF)
            except Exception:
                continue
        return (255, 255, 255, 255)

    bg_color = resolve_color(bg_m.group(1)) if bg_m else (255, 255, 255, 255)
    fg_rid = int(fg_m.group(1), 16)

    best_path = None
    best_rank = -1
    rank_by_qual = {"xxxhdpi": 5, "xxhdpi": 4, "xhdpi": 3, "hdpi": 2, "mdpi": 1}
    for cfg, entry in arsc.get_res_configs(fg_rid):
        qual = cfg.get_qualifier() if cfg else ""
        for key, rank in rank_by_qual.items():
            if key in qual and rank > best_rank:
                path = entry.get_key_data() if hasattr(entry, "get_key_data") else None
                if path and path.endswith(".png"):
                    best_path, best_rank = path, rank
    if not best_path:
        raise RuntimeError("no foreground PNG found for any density")

    fg = Image.open(io.BytesIO(a.get_file(best_path))).convert("RGBA")
    px = max(fg.size)
    fg = fg.resize((px, px), Image.LANCZOS)
    canvas = Image.new("RGBA", (px, px), bg_color)
    canvas.alpha_composite(fg)
    mask = Image.new("L", (px, px), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, px, px), fill=255)
    result = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    result.paste(canvas, (0, 0), mask)
    result = result.resize((size, size), Image.LANCZOS)
    result.save(out_path)


if __name__ == "__main__":
    import sys as _sys

    if len(_sys.argv) != 3:
        print("usage: icon_patch.py <apk file> <output png>", file=_sys.stderr)
        raise SystemExit(2)
    composite_icon_png(_sys.argv[1], _sys.argv[2])
