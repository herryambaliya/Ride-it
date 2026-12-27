# Third-party inventory / publication checks

The Android project currently depends on upstream OsmAnd code/libraries and
third-party components declared in Gradle. It also reads Google Maps
notifications with the user's enabled permissions. The map layer uses OSM data;
preserve attribution. Firmware uses the ESP32 Arduino core and Adafruit libraries.

Keep the imported files' existing copyright notices. The accompanying
OSMAND_LICENSE_NOTICE.txt is a notice retained from the prior project, not
a grant of a fresh license for Ride-it. Review upstream licenses and any
specific terms for the resources and artifacts actually imported before
making the repository public or distributing APKs. Do not choose MIT or
another project license before that review.

- https://github.com/osmandapp/OsmAnd
- https://www.openstreetmap.org/copyright
- https://github.com/adafruit/Adafruit-GFX-Library
- https://github.com/adafruit/Adafruit_SH110x

Mappls is not a dependency yet. Do not commit provider credentials or route
data into the repository. We will document exact SDK version and terms if added.
