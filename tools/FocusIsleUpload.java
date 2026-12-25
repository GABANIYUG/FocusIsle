// JDK 17+. Run from the FocusIsle root. Never pass a password on the command line.
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.jar.*;
import java.util.zip.ZipFile;
import jdk.security.jarsigner.JarSigner;

class FocusIsleUpload {
    static final String ALIAS = "focusisle-upload";
    static final String BUNDLE = "FocusIsle-upload.aab";
    static final String CERT = "upload_certificate.pem";
    static final Path ROOT = Path.of("").toAbsolutePath().normalize();

    static void require(boolean value, String message) throws IOException {
        if (!value) throw new IOException(message);
    }

    static void outsideGit(Path path) throws IOException {
        require(!path.startsWith(ROOT.toRealPath()), "Keep the keystore outside FocusIsle.");
        for (var p = path; p != null; p = p.getParent()) {
            require(!Files.exists(p.resolve(".git")), "Keep the keystore outside Git.");
        }
    }

    static void runTool(String tool, String... args) throws Exception {
        var exe = File.separatorChar == '\\' ? tool + ".exe" : tool;
        var binary = Path.of(System.getProperty("java.home"), "bin", exe);
        require(Files.isRegularFile(binary), "Missing " + binary + ". Use a full JDK.");
        var command = new ArrayList<String>();
        command.add(binary.toString());
        Collections.addAll(command, args);
        int result = new ProcessBuilder(command).inheritIO().start().waitFor();
        require(result == 0, tool + " exited with code " + result);
    }

    static Console terminal() throws IOException {
        Console console = System.console();
        require(console != null, "Use an interactive PowerShell window without pipes or redirection.");
        return console;
    }

    static void init(Path key) throws Exception {
        terminal();
        require(key.isAbsolute() && key.toString().toLowerCase(Locale.ROOT).endsWith(".p12"),
            "Choose an absolute .p12 path outside your repository.");
        require(!Files.exists(key, LinkOption.NOFOLLOW_LINKS), "Keystore already exists. Reuse it.");
        Path folder = Files.createDirectories(key.getParent()).toRealPath();
        outsideGit(folder);
        System.out.println("Creating a new upload key. For an existing Play app, cancel and reuse its key.");
        runTool("keytool", "-genkeypair", "-storetype", "PKCS12", "-keystore", key.toString(),
            "-alias", ALIAS, "-keyalg", "RSA", "-keysize", "3072", "-validity", "10000",
            "-sigalg", "SHA256withRSA", "-dname", "CN=FocusIsle Upload");
        require(Files.isRegularFile(key), "Missing keystore after keytool.");
        System.out.println("Created " + key + " with alias " + ALIAS);
        System.out.println("Back up the keystore securely and keep the password separately.");
    }

    static KeyStore.PrivateKeyEntry unlock(Path key, String alias) throws Exception {
        Console console = terminal();
        char[] password = console.readPassword("Keystore password: ");
        require(password != null && password.length > 0, "Cancelled.");
        try {
            var store = KeyStore.getInstance(key.toFile(), password);
            require(store.isKeyEntry(alias), "No private key for alias " + alias);
            PrivateKey privateKey;
            try {
                privateKey = (PrivateKey)store.getKey(alias, password);
            } catch (UnrecoverableKeyException differentPassword) {
                char[] other = console.readPassword("Separate key password: ");
                require(other != null && other.length > 0, "Cancelled.");
                try {
                    privateKey = (PrivateKey)store.getKey(alias, other);
                } finally {
                    Arrays.fill(other, '\0');
                }
            }
            return new KeyStore.PrivateKeyEntry(privateKey, store.getCertificateChain(alias));
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    static boolean signatureFile(String name) {
        return name.toUpperCase(Locale.ROOT).matches(
            "META-INF/(MANIFEST\\.MF|[^/]+\\.(SF|RSA|DSA|EC)|SIG-[^/]+)");
    }

    // Reading each entry to the end lets the JDK verify its signature and digest.
    static void verify(Path signed, X509Certificate expected) throws Exception {
        expected.checkValidity();
        try (var jar = new JarFile(signed.toFile(), true)) {
            Set<String> seen = new HashSet<>();
            for (var entries = jar.entries(); entries.hasMoreElements();) {
                var e = entries.nextElement();
                String name = e.getName();
                require(seen.add(name), "Duplicate entry " + name);
                if (e.isDirectory() || signatureFile(name)) continue;
                try (var in = jar.getInputStream(e)) {
                    in.transferTo(OutputStream.nullOutputStream());
                }
                CodeSigner[] signers = e.getCodeSigners();
                require(signers != null && signers.length == 1 &&
                    expected.equals(signers[0].getSignerCertPath().getCertificates().get(0)),
                    "Unsigned entry or unexpected signer in " + name);
            }
            require(seen.containsAll(List.of("BundleConfig.pb", "base/manifest/AndroidManifest.xml",
                "base/dex/classes.dex")), "Missing FocusIsle bundle entries.");
        }
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(expected.getEncoded());
        System.out.println("Upload certificate SHA-256: " + HexFormat.ofDelimiter(":").withUpperCase().formatHex(digest));
        System.out.println("Signature verified against the supplied upload certificate.");
    }

    static void sign(Path key, String alias) throws Exception {
        outsideGit(key.toRealPath());
        require(!alias.equalsIgnoreCase("androiddebugkey"), "Do not use the Android debug key.");
        Path checker = ROOT.resolve("tools/FocusIsleRelease.java");
        require(Files.isRegularFile(checker), "Run in the FocusIsle root after applying Task 7A.");
        runTool("java", checker.toString());
        Path input = ROOT.resolve("app/build/outputs/bundle/release/app-release.aab");
        require(Files.isRegularFile(input), "Run :app:bundleRelease first.");
        try (var zip = new ZipFile(input.toFile())) {
            require(zip.stream().noneMatch(e -> signatureFile(e.getName()) &&
                !e.getName().equalsIgnoreCase("META-INF/MANIFEST.MF")), "Already signed. Use a fresh unsigned bundle.");
        }
        var entry = unlock(key, alias);
        var cert = (X509Certificate)entry.getCertificate();
        cert.checkValidity();
        require(!cert.getSubjectX500Principal().getName().contains("CN=Android Debug"),
            "Do not use the Android debug key.");
        var builder = new JarSigner.Builder(entry).digestAlgorithm("SHA-256");
        if ("RSA".equalsIgnoreCase(entry.getPrivateKey().getAlgorithm())) {
            builder.signatureAlgorithm("SHA256withRSA");
        }
        var signer = builder.build();
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss-SSS"));
        Path parent = Files.createDirectories(ROOT.resolve(".artifacts/upload"));
        Path out = Files.createDirectory(parent.resolve(stamp));
        Path pending = out.resolve("pending.tmp");
        Path signed = out.resolve(BUNDLE);
        try {
            try (var zip = new ZipFile(input.toFile());
                 var stream = Files.newOutputStream(pending, StandardOpenOption.CREATE_NEW)) {
                signer.sign(zip, stream);
            }
            String data = Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(cert.getEncoded());
            Path publicCert = out.resolve(CERT);
            Files.writeString(publicCert, "-----BEGIN CERTIFICATE-----\n" + data +
                "\n-----END CERTIFICATE-----\n", StandardOpenOption.CREATE_NEW);
            verify(pending, cert);
            Files.move(pending, signed);
            System.out.println("Signed bundle: " + signed);
            System.out.println("Public certificate: " + publicCert);
            System.out.println("No upload performed.");
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    public static void main(String[] args) {
        try {
            if (args.length == 2 && args[0].equals("init")) {
                init(Path.of(args[1]));
            } else if ((args.length == 2 || args.length == 3) && args[0].equals("sign")) {
                sign(Path.of(args[1]), args.length == 3 ? args[2] : ALIAS);
            } else if (args.length == 3 && args[0].equals("verify")) {
                try (var in = Files.newInputStream(Path.of(args[2]))) {
                    var cert = CertificateFactory.getInstance("X.509").generateCertificate(in);
                    verify(Path.of(args[1]), (X509Certificate)cert);
                }
            } else {
                throw new IOException("Use init <new.p12>, sign <keystore> [alias], or verify <signed.aab> <trusted.pem>");
            }
        } catch (Exception e) {
            System.err.println("UPLOAD CHECK FAILED - " + e);
            System.exit(1);
        }
    }
}
