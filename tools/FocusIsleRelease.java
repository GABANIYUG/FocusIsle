// Run from the repository root with JDK 17 or later, after assembleRelease and bundleRelease.
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

class FocusIsleRelease {
    static final String APP = "com.yug.focusisle";
    static final String NS = "http://schemas.android.com/apk/res/android";
    static final Set<String> EXPECTED = Set.of("android.permission.POST_NOTIFICATIONS",
        "android.permission.SCHEDULE_EXACT_ALARM", APP + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
    static final List<String> DEMO = List.of("focusisle_demo_database", "focusisle_debug_prefs",
        "Lcom/yug/focusisle/debug/DebugDataSeeder;", "Load Complete Demo Profile", "is_demo_mode");

    static void check(boolean ok, String message) throws IOException {
        if (!ok) throw new IOException(message);
    }

    static String attr(Element e, String name) { return e.getAttributeNS(NS, name); }

    static void checkManifest(InputStream input) throws Exception {
        var f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var root = f.newDocumentBuilder().parse(input).getDocumentElement();
        check(APP.equals(root.getAttribute("package")), "Unexpected application ID");
        Element sdk = (Element)root.getElementsByTagName("uses-sdk").item(0);
        check(sdk != null && Integer.parseInt(attr(sdk,"targetSdkVersion")) >= 36,
            "Review targetSdk. This project expects API 36 or higher.");
        Element app = (Element)root.getElementsByTagName("application").item(0);
        check(app != null && !attr(app,"debuggable").equals("true") && !attr(app,"testOnly").equals("true"),
            "Debuggable or test-only build");
        check(attr(app,"backupAgent").endsWith(".data.local.FocusIsleBackupAgent") &&
            attr(app,"fullBackupOnly").equals("true"), "Restore agent missing");
        boolean launcher = false, alarm = false;
        var all = root.getElementsByTagName("*");
        var permissions = new TreeSet<String>();
        for (int i=0; i<all.getLength(); i++) {
            var element = (Element)all.item(i);
            String name = attr(element,"name");
            if (element.getTagName().startsWith("uses-permission")) permissions.add(name);
            if (!Set.of("activity","activity-alias","provider","receiver","service").contains(element.getTagName()))
                continue;
            if (name.startsWith(".")) name = APP + name;
            boolean exported = attr(element,"exported").equals("true");
            if (name.equals(APP + ".MainActivity")) launcher = exported;
            else if (name.equals(APP + ".notification.FocusSessionAlarmReceiver")) {
                alarm = attr(element,"exported").equals("false");
            } else if (exported) {
                check(name.equals("androidx.profileinstaller.ProfileInstallReceiver") &&
                    attr(element,"permission").equals("android.permission.DUMP"),
                    "Review unexpected exported component " + name);
            }
        }
        System.out.println("Target API " + attr(sdk,"targetSdkVersion") + ". Permissions " + permissions);
        check(launcher && alarm, "Check launcher and private alarm receiver");
        var extra = new TreeSet<>(permissions);
        extra.removeAll(EXPECTED);
        check(extra.isEmpty(), "Review new release permissions " + extra);
    }

    static void checkElf(byte[] data, String name) throws IOException {
        check(data.length >= 64 && data[0] == 127 && data[1] == 'E' && data[2] == 'L' &&
            data[3] == 'F' && data[4] == 2 && data[5] == 1, "Invalid 64-bit ELF " + name);
        var b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        long base = b.getLong(32);
        int stride = Short.toUnsignedInt(b.getShort(54));
        int count = Short.toUnsignedInt(b.getShort(56));
        check(base >= 64 && base <= data.length && stride >= 56 &&
            base + (long)count * stride <= data.length, "Bad ELF headers " + name);
        int loads = 0;
        for (int i=0;i<count;i++) {
            int p = (int)(base + (long)i * stride);
            if (b.getInt(p) != 1) continue;
            loads++;
            long alignment = b.getLong(p+48);
            check(alignment >= 16384 && (alignment & (alignment-1)) == 0 &&
                (b.getLong(p+8) & 16383) == (b.getLong(p+16) & 16383),
                "16 KB ELF alignment failed in " + name + " at LOAD " + loads +
                ". Find the dependency supplying this library and update it before retesting.");
        }
        check(loads > 0, "No loadable segments in " + name);
    }

    static void checkBundle(Path path) throws IOException {
        int dex = 0, libraries = 0;
        boolean profile = false;
        try (var zip = new ZipFile(path.toFile())) {
            check(zip.getEntry("base/manifest/AndroidManifest.xml") != null &&
                  zip.getEntry("BundleConfig.pb") != null, "Missing Android App Bundle entries");
            for (var entries = zip.entries(); entries.hasMoreElements();) {
                var e = entries.nextElement();
                var name = e.getName();
                boolean code = name.matches("[^/]+/dex/classes[0-9]*\\.dex");
                boolean native64 = name.matches("[^/]+/lib/(arm64-v8a|x86_64)/[^/]+\\.so");
                if (!code && !native64) continue;
                try (var in = zip.getInputStream(e)) {
                    byte[] data = in.readAllBytes();
                    if (code) {
                        var s = new String(data, StandardCharsets.ISO_8859_1);
                        check(s.startsWith("dex\n"), "Invalid dex file " + name);
                        for (String marker : DEMO)
                            check(!s.contains(marker), "Demo marker in " + name + " - " + marker);
                        profile |= s.contains("focusisle_database");
                        dex++;
                    } else {
                        checkElf(data, name);
                        System.out.println("16 KB ELF load segments OK - " + name);
                        libraries++;
                    }
                }
            }
        }
        check(dex > 0 && profile, "No production database name found in app code");
        System.out.println("Checked " + dex + " DEX files and " + libraries + " 64-bit native libraries.");
    }

    static Path single(Path folder, String suffix) throws IOException {
        try (var files = Files.walk(folder)) {
            var matches = files.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().endsWith(suffix)).toList();
            check(matches.size() == 1, "Expected one " + suffix + " in " + folder + ", found " + matches.size());
            return matches.get(0);
        }
    }

    public static void main(String[] args) {
        try {
            check(args.length == 0, "Run from the repository root without arguments.");
            Path build = Path.of("app","build");
            Path release = single(build.resolve("outputs/bundle/release"), ".aab");
            var inter = build.resolve("intermediates");
            var merged = inter.resolve("merged_manifests/release");
            if (!Files.isDirectory(merged)) merged = inter.resolve("merged_manifest/release");
            Path xml = single(merged, "AndroidManifest.xml");
            System.out.println("Merged manifest: " + xml);
            try (var input = Files.newInputStream(xml)) { checkManifest(input); }
            System.out.println("Bundle: " + release);
            checkBundle(release);
            System.out.println("Local checks passed. Signing, generated APK ZIP alignment, device behavior " +
                "and Play Console checks remain separate.");
        } catch (Exception e) {
            System.err.println("RELEASE CHECK FAILED - " + e.getMessage());
            System.exit(1);
        }
    }
}
