package thanhcom.site.springboot_modbustcp.controller;

import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.web.bind.annotation.*;
import thanhcom.site.springboot_modbustcp.service.ModbusTcpSlaveService;

import java.util.HashMap;
import java.util.Map;

@RestController
@AllArgsConstructor
@RequestMapping("/modbus")
public class ModbusController {

    private final ModbusTcpSlaveService modbusService;

    @PostMapping("/call")
    public Map<String, Object> call(@RequestBody ModbusRequest req) {
        Map<String, Object> result = new HashMap<>();
        try {
            switch (req.getFunction().toLowerCase()) {
                case "readholding" -> result.put("data", modbusService.getHoldingCache(
                        req.getHost(), req.getPort(), req.getUnitId(), req.getAddress(), req.getQuantity()
                ));
                case "readinput" -> result.put("data", modbusService.getInputCache(
                        req.getHost(), req.getPort(), req.getUnitId(), req.getAddress(), req.getQuantity()
                ));
                case "readcoils" -> result.put("data", modbusService.getCoilCache(
                        req.getHost(), req.getPort(), req.getUnitId(), req.getAddress(), req.getQuantity()
                ));
                case "readdiscrete" -> result.put("data", modbusService.getDiscreteCache(
                        req.getHost(), req.getPort(), req.getUnitId(), req.getAddress(), req.getQuantity()
                ));
                case "writesinglecoil" -> result.put("success", modbusService.writeSingleCoil(
                        req.getHost(), req.getPort(), req.getUnitId(), req.getAddress(), req.isValueBoolean()
                ).get());
                case "writemultiplecoils" -> result.put("success", modbusService.writeMultipleCoils(
                        req.getHost(), req.getPort(), req.getUnitId(), req.getAddress(), req.getValuesBoolean()
                ).get());
                case "writefloat" -> result.put("success", modbusService.writeFloat32(
                        req.getHost(), req.getPort(), req.getUnitId(), req.getAddress(), req.getValueFloat()
                ).get());
                default -> result.put("error", "Unknown function: " + req.getFunction());
            }
        } catch (Exception e) {
            result.put("error", e.getMessage());
        }
        return result;
    }

    @Data
    public static class ModbusRequest {
        private String host;
        private int port;
        private int unitId;
        private String function;
        private int address;
        private int quantity;
        private float valueFloat;
        private boolean valueBoolean;
        private boolean[] valuesBoolean;
    }
}

