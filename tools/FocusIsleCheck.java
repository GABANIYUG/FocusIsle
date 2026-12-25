// Run from the repository root with JDK 17 or newer. No external dependencies.
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

class FocusIsleCheck {
    static final String APP = "com.yug.focusisle";
    static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    static String adb, device;

    public static void main(String[] args) {
        try {
            String mode = args.length == 0 ? "--check" : args[0];
            if (mode.equals("--self-test")) { selfTest(); return; }
            if (args.length > 1 || !Set.of("--check","--launch","--test-emulator").contains(mode))
                throw new IOException("Use --check, --launch, --test-emulator or --self-test.");
            adb = findAdb();
            String list = text("devices");
            System.out.println(list);
            device = selectDevice(list);
            if (!text("shell","getprop","sys.boot_completed").equals("1"))
                throw new IOException("Android is still booting. Wait for the home screen and retry.");
            if (!text("shell","pm","path","android").contains("package:"))
                throw new IOException("Package Manager is not ready yet.");
            System.out.println("ADB ready on " + device + " (API " +
                text("shell","getprop","ro.build.version.sdk") + ").");
            if (mode.equals("--test-emulator")) {
                if (!device.matches("emulator-[0-9]+") ||
                        !("1".equals(text("shell","getprop","ro.kernel.qemu")) ||
                          "1".equals(text("shell","getprop","ro.boot.qemu"))))
                    throw new IOException("Connected tests are limited to a single spare Android emulator.");
                runTests();
            } else if (mode.equals("--launch")) {
                launch();
            } else {
                System.out.println("Connection check only. No tests ran.");
            }
        } catch (Exception problem) {
            System.err.println("CHECK FAILED - " + problem.getMessage());
            System.exit(1);
        }
    }

    static String findAdb() throws IOException {
        Properties props = new Properties();
        Path local = Path.of("local.properties");
        if (Files.exists(local)) try (InputStream in = Files.newInputStream(local)) { props.load(in); }
        for (String sdk : new String[]{props.getProperty("sdk.dir"), System.getenv("ANDROID_HOME"),
                System.getenv("ANDROID_SDK_ROOT"), "D:\\Android\\sdk"}) {
            if (sdk == null || sdk.isBlank()) continue;
            Path path = Path.of(sdk, "platform-tools", WINDOWS ? "adb.exe" : "adb");
            if (Files.isRegularFile(path)) return path.toAbsolutePath().toString();
        }
        return WINDOWS ? "adb.exe" : "adb";
    }

    static String selectDevice(String list) throws IOException {
        var devices = list.lines().map(String::trim)
            .filter(s -> !s.isBlank() && !s.startsWith("List of devices") && !s.startsWith("*"))
            .toList();
        if (devices.size() != 1)
            throw new IOException("Start one emulator or connect one test device. Disconnect other devices.");
        var entry = devices.get(0).split("\\s+");
        if (entry.length < 2 || !entry[1].equals("device"))
            throw new IOException("ADB cannot reach " + devices.get(0) +
                ". For an offline emulator use Device Manager > Cold Boot and wait for Android.");
        return entry[0];
    }

    static byte[] command(String... args) throws Exception {
        var cmd = new ArrayList<String>();
        cmd.add(adb);
        if (device != null) { cmd.add("-s"); cmd.add(device); }
        cmd.addAll(List.of(args));
        var p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var read = CompletableFuture.supplyAsync(() -> {
            try (var in = p.getInputStream()) { return in.readAllBytes(); }
            catch (IOException ex) { throw new UncheckedIOException(ex); }
        });
        if (!p.waitFor(35, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IOException("ADB timed out. Check the emulator and rerun --check.");
        }
        var bytes = read.get(5, TimeUnit.SECONDS);
        if (p.exitValue() != 0) throw new IOException("ADB command failed: " + String.join(" ", args));
        return bytes;
    }

    static String text(String... args) throws Exception {
        return new String(command(args), StandardCharsets.UTF_8).trim();
    }

    static boolean focused() throws Exception {
        return text("shell","dumpsys","window").lines()
            .anyMatch(s -> s.contains("mCurrentFocus=") && s.contains(APP + "/"));
    }

    static void launch() throws Exception {
        String start = text("shell","am","start","-W","-a","android.intent.action.MAIN",
            "-c","android.intent.category.LAUNCHER","-n", APP + "/.MainActivity");
        System.out.println(start);
        if (!start.contains("Status: ok") || start.contains("Error:"))
            throw new IOException("Launch did not succeed. Confirm FocusIsle is installed and the device is unlocked.");
        String frame = "UNKNOWN";
        for (int attempt = 0; attempt < 4; attempt++) {
            Thread.sleep(1200);
            if (!focused()) continue;
            byte[] png = command("exec-out","screencap","-p");
            try (var stream = new ByteArrayInputStream(png)) {
                ImageIO.setUseCache(false);
                var image = ImageIO.read(stream);
                if (image == null) throw new IOException("Android returned no readable screenshot.");
                frame = classify(image);
            }
            if (!focused()) continue;
            System.out.println("Foreground FocusIsle frame: " + frame);
            if (frame.equals("CONTENT")) {
                System.out.println("Visible pixel variation. Check the Home controls visually before signing off.");
                return;
            }
        }
        if (!focused())
            throw new IOException("FocusIsle is not the focused window. Check the lock screen, dialogs or a crash.");
        throw new IOException("No visible app content confirmed (" + frame + "). Compare Android Home and FocusIsle.");
    }

    // Ignore system bars. A uniform splash screen does not count as a rendered app.
    static String classify(BufferedImage image) {
        int lo = 255, hi = 0, lit = 0, total = 0;
        for (int y = 10; y < 90; y++) for (int x = 4; x < 96; x++) {
            int rgb = image.getRGB(image.getWidth()*x/100, image.getHeight()*y/100);
            int v = ((rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255)) / 3;
            lo = Math.min(lo,v);
            hi = Math.max(hi,v);
            if (v > 20) lit++;
            total++;
        }
        if (lit < total/100) return "BLACK";
        return hi - lo < 20 ? "UNIFORM" : "CONTENT";
    }

    static void runTests() throws Exception {
        long started = System.currentTimeMillis();
        var builder = WINDOWS
            ? new ProcessBuilder("cmd.exe","/d","/c","gradlew.bat",":app:connectedDebugAndroidTest")
            : new ProcessBuilder("sh","./gradlew",":app:connectedDebugAndroidTest");
        int code = builder.inheritIO().start().waitFor();
        if (code != 0) throw new IOException("Gradle exited with code " + code + ". Check the first error above.");
        checkReports(Path.of("app","build","outputs","androidTest-results","connected","debug"), started);
    }

    static void checkReports(Path reports, long started) throws Exception {
        if (!Files.isDirectory(reports)) throw new IOException("No connected Android test XML directory found.");
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        int passed = 0;
        boolean smoke = false;
        try (var paths = Files.walk(reports)) {
            for (var file : paths.filter(f -> f.getFileName().toString().endsWith(".xml")).toList()) {
                if (Files.getLastModifiedTime(file).toMillis() < started) continue;
                var cases = factory.newDocumentBuilder().parse(file.toFile()).getElementsByTagName("testcase");
                for (int i=0; i<cases.getLength(); i++) {
                    var test = (Element)cases.item(i);
                    if (test.getElementsByTagName("failure").getLength() > 0 ||
                        test.getElementsByTagName("error").getLength() > 0)
                        throw new IOException("Failed test " + test.getAttribute("name"));
                    if (test.getElementsByTagName("skipped").getLength() > 0) continue;
                    passed++;
                    if (test.getAttribute("classname").endsWith(".FocusIsleLaunchTest") &&
                        test.getAttribute("name").startsWith("homeDrawsAndJournalSurvivesRecreation")) smoke = true;
                }
            }
        }
        if (passed == 0) throw new IOException("No fresh executed tests found. Inspect the connected test report.");
        if (!smoke) throw new IOException("No successful Task 6D launch test in the new report.");
        System.out.println(passed + " passing cases in fresh XML, including the launch check.");
    }

    static void selfTest() throws Exception {
        for (String bad : List.of("", "emulator-5554\toffline", "usb\tunauthorized",
                "a\tdevice\nb\tdevice")) {
            try { selectDevice(bad); throw new AssertionError("Accepted " + bad); }
            catch (IOException expected) { }
        }
        if (!selectDevice("List of devices attached\nemulator-5554\tdevice").equals("emulator-5554"))
            throw new AssertionError();
        var test = new BufferedImage(200, 400, BufferedImage.TYPE_INT_RGB);
        var g = test.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(60,390,80,3);
        if (!classify(test).equals("BLACK")) throw new AssertionError();
        g.fillRect(0,0,200,400);
        if (!classify(test).equals("UNIFORM")) throw new AssertionError();
        g.setColor(java.awt.Color.DARK_GRAY);
        g.fillRect(8,70,160,40);
        g.dispose();
        if (!classify(test).equals("CONTENT")) throw new AssertionError();
        Path dir = Files.createTempDirectory("focusisle-tests");
        Path xml = dir.resolve("TEST-sample.xml");
        String prefix = "<testsuite><testcase classname='com.yug.focusisle.FocusIsleLaunchTest' " +
                "name='homeDrawsAndJournalSurvivesRecreation'>";
        String suffix = "</testcase></testsuite>";
        try {
            for (String body : List.of("<testsuite/>", prefix + "<skipped/>" + suffix,
                    prefix + "<failure/>" + suffix, prefix + "<error/>" + suffix,
                    "<testsuite><testcase name='unrelated'/></testsuite>")) {
                Files.writeString(xml, body);
                try { checkReports(dir, 0); throw new AssertionError("Bad report accepted"); }
                catch (IOException expected) { }
            }
            Files.writeString(xml, prefix + suffix);
            try { checkReports(dir, Long.MAX_VALUE); throw new AssertionError("Stale report accepted"); }
            catch (IOException expected) { }
            System.out.print("Synthetic sample only: ");
            checkReports(dir, 0);
        } finally {
            Files.deleteIfExists(xml);
            Files.deleteIfExists(dir);
        }
        System.out.println("Device parsing, synthetic frames and test reports passed. No Android device was used.");
    }
}
