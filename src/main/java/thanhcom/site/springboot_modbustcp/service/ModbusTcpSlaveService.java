package thanhcom.site.springboot_modbustcp.service;

import com.digitalpetri.modbus.client.ModbusTcpClient;
import com.digitalpetri.modbus.pdu.*;
import com.digitalpetri.modbus.tcp.Netty;
import com.digitalpetri.modbus.tcp.client.NettyTcpClientTransport;
import com.digitalpetri.modbus.tcp.client.NettyTimeoutScheduler;
import io.netty.buffer.ByteBuf;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;

@Service
public class ModbusTcpSlaveService {

    private final Map<String, ModbusTcpClient> clientCache = new ConcurrentHashMap<>();
    private final Map<String, Object> dataCache = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
    private final ExecutorService pool = Executors.newFixedThreadPool(10);
    private final List<String> devices = new ArrayList<>();

    @Value("${modbus.cache-interval:10}")
    private int cacheIntervalSeconds; // cache interval có thể config

    // ====================== GET/CREATE CLIENT ======================
    private ModbusTcpClient getClient(String host, int port) throws Exception {
        String key = host + ":" + port;

        if (clientCache.containsKey(key)) {
            ModbusTcpClient cli = clientCache.get(key);
            if (!cli.isConnected()) {
                try { cli.disconnect(); } catch (Exception ignored) {}
                try { cli.connect(); } catch (Exception e) {
                    System.err.println("Reconnect failed: " + key);
                    return null;
                }
            }
            return cli;
        }

        return clientCache.computeIfAbsent(key, k -> {
            try {
                NettyTcpClientTransport transport = NettyTcpClientTransport.create(cfg -> {
                    cfg.hostname = host;
                    cfg.port = port;
                });

                ModbusTcpClient cli = ModbusTcpClient.create(
                        transport,
                        cfg -> cfg.timeoutScheduler = new NettyTimeoutScheduler(Netty.sharedWheelTimer())
                );

                cli.connect();
                return cli;
            } catch (Exception e) {
                throw new RuntimeException("Không thể connect Modbus " + host + ":" + port, e);
            }
        });
    }

    // ====================== CACHE SCHEDULER ======================
    @PostConstruct
    public void startCacheScheduler() {
        scheduler.scheduleAtFixedRate(this::refreshCache, 0, cacheIntervalSeconds, TimeUnit.SECONDS);
    }

    private void refreshCache() {
        for (String device : devices) {
            String[] parts = device.split(":");
            String host = parts[0];
            int port = Integer.parseInt(parts[1]);
            int unitId = Integer.parseInt(parts[2]);
            int address = Integer.parseInt(parts[3]);
            int qty = Integer.parseInt(parts[4]);
            String type = parts[5];

            try {
                ModbusTcpClient cli = getClient(host, port);
                if (cli == null || !cli.isConnected()) throw new Exception("Device offline");

                switch (type) {
                    case "HR" -> {
                        Object rsp = cli.readHoldingRegisters(unitId, new ReadHoldingRegistersRequest(address, qty));
                        byte[] raw = extract(rsp);
                        int[] data = parseRegisters(raw, qty);
                        dataCache.put(device, data);
                    }
                    case "IR" -> {
                        Object rsp = cli.readInputRegisters(unitId, new ReadInputRegistersRequest(address, qty));
                        byte[] raw = extract(rsp);
                        int[] data = parseRegisters(raw, qty);
                        dataCache.put(device, data);
                    }
                    case "COIL" -> {
                        Object rsp = cli.readCoils(unitId, new ReadCoilsRequest(address, qty));
                        byte[] raw = extract(rsp);
                        boolean[] data = parseBits(raw, qty);
                        dataCache.put(device, data);
                    }
                    case "DI" -> {
                        Object rsp = cli.readDiscreteInputs(unitId, new ReadDiscreteInputsRequest(address, qty));
                        byte[] raw = extract(rsp);
                        boolean[] data = parseBits(raw, qty);
                        dataCache.put(device, data);
                    }
                }
            } catch (Exception e) {
                // device offline → trả về 0/false
                switch (type) {
                    case "HR","IR" -> dataCache.put(device, new int[qty]);
                    case "COIL","DI" -> dataCache.put(device, new boolean[qty]);
                }
            }
        }
    }

    public void addDeviceToCache(String host, int port, int unitId, int address, int qty, String type) {
        String key = host + ":" + port + ":" + unitId + ":" + address + ":" + qty + ":" + type;
        if (!devices.contains(key)) devices.add(key);
    }

    // ====================== GET CACHE ======================
    public int[] getHoldingCache(String host, int port, int unitId, int address, int qty) throws Exception {
        addDeviceToCache(host, port, unitId, address, qty, "HR");
        String key = host + ":" + port + ":" + unitId + ":" + address + ":" + qty + ":HR";
        ModbusTcpClient cli = getClient(host, port);
        if (cli == null || !cli.isConnected()) return new int[qty];
        return (int[]) dataCache.getOrDefault(key, new int[qty]);
    }

    public int[] getInputCache(String host, int port, int unitId, int address, int qty) throws Exception {
        addDeviceToCache(host, port, unitId, address, qty, "IR");
        String key = host + ":" + port + ":" + unitId + ":" + address + ":" + qty + ":IR";
        ModbusTcpClient cli = getClient(host, port);
        if (cli == null || !cli.isConnected()) return new int[qty];
        return (int[]) dataCache.getOrDefault(key, new int[qty]);
    }

    public boolean[] getCoilCache(String host, int port, int unitId, int address, int qty) throws Exception {
        addDeviceToCache(host, port, unitId, address, qty, "COIL");
        String key = host + ":" + port + ":" + unitId + ":" + address + ":" + qty + ":COIL";
        ModbusTcpClient cli = getClient(host, port);
        if (cli == null || !cli.isConnected()) return new boolean[qty];
        return (boolean[]) dataCache.getOrDefault(key, new boolean[qty]);
    }

    public boolean[] getDiscreteCache(String host, int port, int unitId, int address, int qty) throws Exception {
        addDeviceToCache(host, port, unitId, address, qty, "DI");
        String key = host + ":" + port + ":" + unitId + ":" + address + ":" + qty + ":DI";
        ModbusTcpClient cli = getClient(host, port);
        if (cli == null || !cli.isConnected()) return new boolean[qty];
        return (boolean[]) dataCache.getOrDefault(key, new boolean[qty]);
    }

    // ====================== WRITE ======================
    public Future<Boolean> writeSingleCoil(String host, int port, int unitId, int address, boolean value) {
        return pool.submit(() -> {
            ModbusTcpClient cli = getClient(host, port);
            if (cli == null || !cli.isConnected()) return false;
            int v = value ? 0xFF00 : 0x0000;
            Object rsp = cli.writeSingleCoil(unitId, new WriteSingleCoilRequest(address, v));
            return rsp != null;
        });
    }

    public Future<Boolean> writeMultipleCoils(String host, int port, int unitId, int address, boolean[] values) {
        return pool.submit(() -> {
            ModbusTcpClient cli = getClient(host, port);
            if (cli == null || !cli.isConnected()) return false;
            BitSet bits = new BitSet(values.length);
            for (int i = 0; i < values.length; i++) if (values[i]) bits.set(i);
            byte[] bytes = bits.toByteArray();
            Object rsp = cli.writeMultipleCoils(unitId, new WriteMultipleCoilsRequest(address, values.length, bytes));
            return rsp != null;
        });
    }

    public Future<Boolean> writeFloat32(String host, int port, int unitId, int address, float value) {
        return pool.submit(() -> {
            ModbusTcpClient cli = getClient(host, port);
            if (cli == null || !cli.isConnected()) return false;
            int bits = Float.floatToIntBits(value);
            byte[] bytes = new byte[4];
            bytes[0] = (byte) ((bits >> 24) & 0xFF);
            bytes[1] = (byte) ((bits >> 16) & 0xFF);
            bytes[2] = (byte) ((bits >> 8) & 0xFF);
            bytes[3] = (byte) (bits & 0xFF);
            Object rsp = cli.writeMultipleRegisters(unitId, new WriteMultipleRegistersRequest(address, 2, bytes));
            return rsp != null;
        });
    }

    // ====================== PARSER ======================
    private byte[] extract(Object rsp) throws Exception {
        if (rsp == null) return null;
        Class<?> c = rsp.getClass();

        for (String m : new String[]{"getRegisters", "getCoils"}) {
            try {
                Method mm = c.getMethod(m);
                Object v = mm.invoke(rsp);
                if (v != null) return extractRaw(v);
            } catch (Exception ignored) {}
        }

        for (String f : new String[]{"registers", "coils"}) {
            try {
                Field ff = c.getDeclaredField(f);
                ff.setAccessible(true);
                Object v = ff.get(rsp);
                if (v != null) return extractRaw(v);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private byte[] extractRaw(Object v) {
        if (v instanceof ByteBuf buf) {
            byte[] b = new byte[buf.readableBytes()];
            buf.getBytes(buf.readerIndex(), b);
            return b;
        }
        if (v instanceof byte[]) return (byte[]) v;
        return null;
    }

    private int[] parseRegisters(byte[] raw, int qty) {
        int[] out = new int[qty];
        if (raw == null) return out;
        int max = Math.min(qty, raw.length / 2);
        for (int i = 0; i < max; i++) {
            int hi = raw[i * 2] & 0xFF;
            int lo = raw[i * 2 + 1] & 0xFF;
            out[i] = (hi << 8) | lo;
        }
        return out;
    }

    private boolean[] parseBits(byte[] raw, int qty) {
        boolean[] out = new boolean[qty];
        if (raw == null) return out;
        BitSet bits = BitSet.valueOf(raw);
        for (int i = 0; i < qty; i++) out[i] = bits.get(i);
        return out;
    }

    @PreDestroy
    public void shutdown() {
        pool.shutdownNow();
        scheduler.shutdownNow();
        clientCache.values().forEach(c -> {
            try { c.disconnect(); } catch (Exception ignored) {}
        });
    }
}
