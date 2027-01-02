import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

public class Repro {
    
    static void sh(final String command) throws Exception {
        new ProcessBuilder("bash", "-c", command).inheritIO().start().waitFor();
    }
    
    public static void main(final String[] args) throws Exception {
        System.out.println("REPRO java=" + System.getProperty("java.version") + " os=" + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"));
        char[] chars = new char[16 << 20];
        Arrays.fill(chars, '-');
        String message = new String(chars);
        for (int delay : new int[] {-1, 300, 2000}) {
            Map<String, Integer> tally = new TreeMap<>();
            int dumped = 0;
            for (int i = 0; i < (2000 == delay ? 40 : Integer.parseInt(args[0])); i++) {
                try (ServerSocket server = new ServerSocket(0); Socket client = new Socket("127.0.0.1", server.getLocalPort())) {
                    Socket accepted = server.accept();
                    String[] writerResult = {"running"};
                    Thread writer = new Thread(() -> {
                        try {
                            accepted.setSoLinger(true, 0);
                            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(accepted.getOutputStream(), StandardCharsets.UTF_8));
                            out.append(message);
                            out.flush();
                            writerResult[0] = "completed";
                        } catch (final IOException ex) {
                            writerResult[0] = ex.toString();
                        }
                    }, "writer");
                    writer.setDaemon(true);
                    writer.start();
                    client.setSoTimeout(5000);
                    InputStream in = client.getInputStream();
                    in.read();
                    byte[] buffer = new byte[65536];
                    long total = 1;
                    if (delay < 0) {
                        // A client which is slow but keeps receiving while the connection is aborted.
                        long until = System.nanoTime() + (long) (Math.random() * 40_000_000L);
                        while (System.nanoTime() < until) {
                            total += Math.max(0, in.read(buffer, 0, 4096));
                        }
                    } else {
                        Thread.sleep(delay);
                    }
                    long start = System.nanoTime();
                    accepted.close();
                    long closeMillis = (System.nanoTime() - start) / 1_000_000;
                    String result;
                    try {
                        for (int n = in.read(buffer); -1 != n; n = in.read(buffer)) {
                            total += n;
                        }
                        result = "EOF";
                    } catch (final SocketTimeoutException ex) {
                        result = "TIMEOUT";
                    } catch (final SocketException ex) {
                        result = "RESET";
                    }
                    writer.join(2000);
                    tally.merge(result + (writer.isAlive() ? "+writerAlive" : ""), 1, Integer::sum);
                    if ("TIMEOUT".equals(result) && dumped++ < 1) {
                        System.out.println("REPRO TIMEOUT delay=" + delay + " iteration=" + i + " received=" + total + " closeMillis=" + closeMillis + " writer=" + writerResult[0] + " alive=" + writer.isAlive());
                        for (StackTraceElement each : writer.getStackTrace()) {
                            System.out.println("REPRO   at " + each);
                        }
                        int port = server.getLocalPort();
                        sh("echo 'REPRO netstat'; netstat -an -p tcp | grep '\\." + port + " '; echo 'REPRO lsof'; lsof -nP -iTCP:" + port);
                        sh("sleep 1; echo 'REPRO tcpdump'; sudo tcpdump -nn -r /tmp/lo.pcap 'port " + port + "' 2>/dev/null | tail -30");
                        try {
                            client.getOutputStream().write('x');
                            Thread.sleep(500);
                            System.out.println("REPRO after writing from the client: read=" + in.read(buffer));
                        } catch (final IOException ex) {
                            System.out.println("REPRO after writing from the client: " + ex);
                        }
                    }
                    accepted.close();
                }
            }
            System.out.println("REPRO delay=" + delay + " " + tally);
        }
    }
}
