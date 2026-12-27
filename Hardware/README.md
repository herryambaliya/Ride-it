# Hardware

## Working prototype

| Part | Status |
| --- | --- |
| ESP32 DevKit V1 (ESP32-WROOM) | Existing |
| 1.3-inch 128x64 SH1106G I2C OLED | Existing (address 0x3C) |
| Momentary buttons | 2 installed |
| Jumper wires / breadboard | Existing |
| USB power | Bench testing |

### Verified firmware pin assignments

OLED uses `Wire.begin(21,22)` and buttons use internal pull-ups.

| Component/pin | ESP32 |
| --- | --- |
| OLED VCC | 3.3 V if supported by your module (retain tested wiring) |
| OLED GND | GND |
| OLED SDA | GPIO21 |
| OLED SCL | GPIO22 |
| Previous button | GPIO25 to GND |
| Next button | GPIO26 to GND |

Keep connections unchanged for the migration. Long press Previous returns Home;
long press Next returns Navigation. GPIO27/32 were reserved for OLED expansion;
they are not yet assigned to actual new buttons or TFT.

## Planned colour screen and bike installation

- 2.8-inch 240x320 SPI TFT candidate (controller and module pinout to confirm).
- Final switch wiring, mounting, weatherproof housing and regulated ignition-fed
  protected power are not implemented. Do not connect the ESP32 directly to
  the motorcycle battery. Verify the actual module, supply protection and
  outdoor readability before permanent installation.
