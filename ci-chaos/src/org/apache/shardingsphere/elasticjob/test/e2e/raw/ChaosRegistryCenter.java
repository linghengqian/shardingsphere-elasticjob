package org.apache.shardingsphere.elasticjob.test.e2e.raw;

import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Diagnostic only: delays the registry operations of the product threads at random and keeps a trace of the operations on the nodes of interest.
 */
public final class ChaosRegistryCenter {
    
    private static final ConcurrentLinkedQueue<String> TRACE = new ConcurrentLinkedQueue<>();
    
    private static volatile long start = System.nanoTime();
    
    private static volatile CoordinatorRegistryCenter unwrapped;
    
    public static CoordinatorRegistryCenter unwrap() {
        return unwrapped;
    }
    
    public static CoordinatorRegistryCenter wrap(final CoordinatorRegistryCenter real) {
        unwrapped = real;
        return (CoordinatorRegistryCenter) Proxy.newProxyInstance(CoordinatorRegistryCenter.class.getClassLoader(), new Class<?>[]{CoordinatorRegistryCenter.class}, (proxy, method, args) -> {
            String thread = Thread.currentThread().getName();
            boolean product = !"main".equals(thread);
            if (product && !"watch".equals(method.getName())) {
                delay();
            }
            String key = null != args && args.length > 0 && args[0] instanceof String ? (String) args[0] : null;
            boolean traced = null != key && (key.contains("failover") || key.contains("misfire") || key.contains("necessary") || key.contains("processing") || key.endsWith("/fence")
                    || key.endsWith("/instance") || key.contains("/instances/") || key.endsWith("/running"));
            Object result;
            try {
                result = method.invoke(real, args);
            } catch (final InvocationTargetException ex) {
                if (traced) {
                    add(thread, method.getName() + " " + key + " threw " + ex.getCause());
                }
                throw ex.getCause();
            }
            if (traced) {
                boolean read = method.getName().startsWith("is") || method.getName().startsWith("get");
                StringBuilder line = new StringBuilder(method.getName()).append(' ').append(key.substring(key.indexOf('/', 1) + 1));
                for (int i = 1; i < args.length; i++) {
                    line.append(' ').append(args[i] instanceof String || args[i] instanceof Boolean || args[i] instanceof Number || null == args[i] ? String.valueOf(args[i]) : "..");
                }
                if (null != method.getReturnType() && void.class != method.getReturnType()) {
                    line.append(" -> ").append(result);
                }
                if (!read || Boolean.getBoolean("chaos.reads")) {
                    add(thread, line.toString());
                }
            }
            return result;
        });
    }
    
    private static void delay() {
        double spike = Double.parseDouble(System.getProperty("chaos.spike", "0.001"));
        double slow = Double.parseDouble(System.getProperty("chaos.slow", "0.01"));
        double dice = ThreadLocalRandom.current().nextDouble();
        long millis = 0L;
        if (dice < spike) {
            millis = ThreadLocalRandom.current().nextLong(1000L, 1400L);
        } else if (dice < spike + slow) {
            millis = ThreadLocalRandom.current().nextLong(10L, 80L);
        } else if (dice < spike + slow + 0.1D) {
            millis = ThreadLocalRandom.current().nextLong(1L, 8L);
        }
        if (0L == millis) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
    
    public static void add(final String thread, final String line) {
        TRACE.add(String.format("%8.1f %-28s %s", (System.nanoTime() - start) / 1_000_000.0, thread.length() > 28 ? thread.substring(thread.length() - 28) : thread, line));
    }
    
    public static void clear() {
        TRACE.clear();
        start = System.nanoTime();
    }
    
    public static List<String> trace() {
        return new ArrayList<>(TRACE);
    }
}
