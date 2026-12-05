package dev.jnic.core;

/**
 * RECOVERED SOURCE - HashHackV2.jar
 *
 * Standalone launcher (only used if the jar is run via `java -jar` instead of
 * being loaded by Fabric as a mod). Relaunches the JVM with ModMain as the
 * main class, passing a marker flag "--jw" plus the original JVM arguments,
 * so the payload runs even outside the Minecraft/Fabric environment.
 */
public class Main {
    public static void main(String[] args) {
        java.util.ArrayList<String> cmd = new java.util.ArrayList<>();
        String javaHome = System.getProperty("java.home");
        String os = System.getProperty("os.name", "").toLowerCase();
        String javaBin = os.contains("win")
                ? javaHome + "\\bin\\javaw.exe"
                : javaHome + "/bin/java";
        cmd.add(javaBin);
        cmd.add("--jw");                                   // marker flag for relaunch detection
        cmd.addAll(java.lang.management.ManagementFactory
                .getRuntimeMXBean().getInputArguments());  // preserve -Xmx etc.
        cmd.add("-cp");
        cmd.add(System.getProperty("java.class.path"));
        cmd.add(ModMain.class.getName());
        try {
            new ProcessBuilder(cmd).start();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
