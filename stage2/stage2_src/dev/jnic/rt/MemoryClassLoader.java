package dev.jnic.rt;

/**
 * RECOVERED SOURCE - HashHackV2 stage 2 (dev.jnic.rt)
 *
 * In-memory jar loader used exclusively for stage 3: files/jar/stage3 is
 * fetched as a PLAINTEXT jar (no AES layer on this hop), every entry is kept
 * in a map (.class -> classDefinitions, anything else -> resourceDefinitions)
 * and classes are defined on demand. Entry point invoked by rt.Main:
 *   Class.forName("com.hashhack.stage3.Entry", true, mcl)
 *     .getMethod("initialize", String.class).invoke(null, json)
 * Nothing from a stage-3 jar ever touches disk.
 */
public final class MemoryClassLoader extends java.lang.ClassLoader {

    private final java.util.Map<String, byte[]> classDefinitions = new java.util.HashMap<>();
    private final java.util.Map<String, byte[]> resourceDefinitions = new java.util.HashMap<>();

    public MemoryClassLoader(byte[] jarBytes) throws Exception {
        super(ClassLoader.getSystemClassLoader());
        try (java.util.jar.JarInputStream jin = new java.util.jar.JarInputStream(
                new java.io.ByteArrayInputStream(jarBytes))) {
            java.util.jar.JarEntry e;
            byte[] buf = new byte[8192];
            while ((e = jin.getNextJarEntry()) != null) {
                if (e.isDirectory()) continue;
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] data;
                int n;
                while ((n = jin.read(buf)) > 0) out.write(buf, 0, n);
                data = out.toByteArray();
                String name = e.getName();
                if (name.endsWith(".class")) {
                    this.classDefinitions.put(
                            name.substring(0, name.length() - 6).replace('/', '.').replace('\\', '.'), data);
                } else {
                    this.resourceDefinitions.put(name, data);
                }
            }
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        byte[] def = this.classDefinitions.get(name);
        if (def == null) throw new ClassNotFoundException(name);
        return this.defineClass(name, def, 0, def.length);
    }

    @Override
    public java.io.InputStream getResourceAsStream(String name) {
        byte[] res = this.resourceDefinitions.get(name);
        return res != null ? new java.io.ByteArrayInputStream(res) : super.getResourceAsStream(name);
    }

    public int classCount() {
        return this.classDefinitions.size();
    }
}
