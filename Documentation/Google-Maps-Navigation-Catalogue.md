# Google Maps / Ride-it navigation catalogue

December 2026 reference and acceptance matrix. This covers the 66 named constants of the documented preview Navigation SDK Maneuver interface. The standalone consumer Maps app does not promise this enumeration, field schema, or English wording through its notifications. The SDK is not installed by this patch. The mapping column is a design mapping onto the existing 33 non-UNKNOWN Ride-it maneuver codes, not a claim of a tested SDK integration. Accuracy depends on the evidence actually received.

| SDK constant | Meaning | Ride-it representation | Restrictions |
|---|---|---|---|
| DEPART | Start route | HEAD / WAIT | Use heading if stated; no invented direction. |
| DESTINATION | Arrival | D / ARRIVED | Distinct side when supplied. |
| DESTINATION_LEFT | Destination on left | DL | Distinct side when supplied. |
| DESTINATION_RIGHT | Destination on right | DR | Distinct side when supplied. |
| FERRY_BOAT | Boat crossing | FB |  |
| FERRY_TRAIN | Rail ferry crossing | FT |  |
| FORK_LEFT | Fork left | FL |  |
| MERGE_LEFT | Merge left | ML |  |
| FORK_RIGHT | Fork right | FR |  |
| MERGE_RIGHT | Merge right | MR |  |
| MERGE_UNSPECIFIED | Merge, side not known | M | No guessed arrow. |
| NAME_CHANGE | Road name changes | C | No extra turn if none stated. |
| OFF_RAMP_KEEP_LEFT | Leave highway: keep left | EL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_KEEP_RIGHT | Leave highway: keep right | ER | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_LEFT | Leave highway: left | EL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_RIGHT | Leave highway: right | ER | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_SHARP_LEFT | Leave highway: sharp left | EL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_SHARP_RIGHT | Leave highway: sharp right | ER | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_SLIGHT_LEFT | Leave highway: slight left | EL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_SLIGHT_RIGHT | Leave highway: slight right | ER | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_UNSPECIFIED | Leave highway: unspecified | EX | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_U_TURN_CLOCKWISE | Leave highway: u turn clockwise | EX | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| OFF_RAMP_U_TURN_COUNTERCLOCKWISE | Leave highway: u turn counterclockwise | EX | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_KEEP_LEFT | Join highway: keep left | RL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_KEEP_RIGHT | Join highway: keep right | RR | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_LEFT | Join highway: left | RL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_RIGHT | Join highway: right | RR | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_SHARP_LEFT | Join highway: sharp left | RL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_SHARP_RIGHT | Join highway: sharp right | RR | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_SLIGHT_LEFT | Join highway: slight left | RL | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_SLIGHT_RIGHT | Join highway: slight right | RR | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_UNSPECIFIED | Join highway: unspecified | RP | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_U_TURN_CLOCKWISE | Join highway: u turn clockwise | RP | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ON_RAMP_U_TURN_COUNTERCLOCKWISE | Join highway: u turn counterclockwise | RP | Side retained; ramp sharpness/U-turn circulation not separately encoded. |
| ROUNDABOUT_CLOCKWISE | Enter circle clockwise | RB / unknown | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_EXIT_CLOCKWISE | Leave circle clockwise | RB / unknown | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_LEFT_CLOCKWISE | left circle clockwise | RB / L | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_RIGHT_CLOCKWISE | right circle clockwise | RB / R | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SHARP_LEFT_CLOCKWISE | sharp left circle clockwise | RB / HL | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SHARP_RIGHT_CLOCKWISE | sharp right circle clockwise | RB / HR | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SLIGHT_LEFT_CLOCKWISE | slight left circle clockwise | RB / SL | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SLIGHT_RIGHT_CLOCKWISE | slight right circle clockwise | RB / SR | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_STRAIGHT_CLOCKWISE | straight circle clockwise | RB / S | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_U_TURN_CLOCKWISE | u turn circle clockwise | RB / U | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_COUNTERCLOCKWISE | Enter circle counterclockwise | RB / unknown | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_EXIT_COUNTERCLOCKWISE | Leave circle counterclockwise | RB / unknown | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_LEFT_COUNTERCLOCKWISE | left circle counterclockwise | RB / L | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_RIGHT_COUNTERCLOCKWISE | right circle counterclockwise | RB / R | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SHARP_LEFT_COUNTERCLOCKWISE | sharp left circle counterclockwise | RB / HL | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SHARP_RIGHT_COUNTERCLOCKWISE | sharp right circle counterclockwise | RB / HR | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SLIGHT_LEFT_COUNTERCLOCKWISE | slight left circle counterclockwise | RB / SL | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_SLIGHT_RIGHT_COUNTERCLOCKWISE | slight right circle counterclockwise | RB / SR | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_STRAIGHT_COUNTERCLOCKWISE | straight circle counterclockwise | RB / S | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| ROUNDABOUT_U_TURN_COUNTERCLOCKWISE | u turn circle counterclockwise | RB / U | Shape and circulation only if explicitly reported or verified route geometry. Entry/exit phase not a separate wire field. |
| STRAIGHT | Continue straight | S |  |
| TURN_KEEP_LEFT | keep left | KL |  |
| TURN_KEEP_RIGHT | keep right | KR |  |
| TURN_LEFT | left | L |  |
| TURN_RIGHT | right | R |  |
| TURN_SHARP_LEFT | sharp left | HL |  |
| TURN_SHARP_RIGHT | sharp right | HR |  |
| TURN_SLIGHT_LEFT | slight left | SL |  |
| TURN_SLIGHT_RIGHT | slight right | SR |  |
| TURN_U_TURN_CLOCKWISE | u turn clockwise | U | Generic U-turn if side/circulation cannot be established. |
| TURN_U_TURN_COUNTERCLOCKWISE | u turn counterclockwise | U | Generic U-turn if side/circulation cannot be established. |
| UNKNOWN | Unknown action | WAIT / LAST | Never infer a maneuver. |

## Routes API
The separate Routes API has 22 enum members: MANEUVER_UNSPECIFIED, TURN_SLIGHT_LEFT, TURN_SHARP_LEFT, UTURN_LEFT, TURN_LEFT, TURN_SLIGHT_RIGHT, TURN_SHARP_RIGHT, UTURN_RIGHT, TURN_RIGHT, STRAIGHT, RAMP_LEFT, RAMP_RIGHT, MERGE, FORK_LEFT, FORK_RIGHT, FERRY, FERRY_TRAIN, ROUNDABOUT_LEFT, ROUNDABOUT_RIGHT, DEPART, NAME_CHANGE, DESTINATION. These are official structured route-step types, not guaranteed notification text.

## Ride-it coverage — representative parser tests
Each wire maneuver has at least one passing host notification fixture. Many real-world wording variants, languages and region-specific cases remain to be sampled.

| Code | Example instruction (synthetic) |
|---|---|
| L | Turn left |
| R | Turn right |
| S | Go straight |
| U | Make a U-turn |
| SL | Turn slightly left |
| SR | Turn slightly right |
| KL | Keep left |
| KR | Keep right |
| RB | At the roundabout |
| M | Merge onto Main Road |
| D | Destination ahead |
| EL | Take the exit on the left |
| ER | Take the exit on the right |
| C | Continue on Main Road |
| HL | Turn sharp left |
| HR | Turn sharp right |
| UL | Make a left U-turn |
| UR | Make a right U-turn |
| FL | Take the left fork |
| FR | Take the right fork |
| ML | Merge left |
| MR | Merge right |
| RL | Take the left ramp |
| RR | Take the right ramp |
| EX | Take exit 7 |
| RP | Take the ramp |
| FO | Take the flyover |
| UP | Take the underpass |
| SV | Take the service road |
| FB | Take the ferry |
| FT | Take the train ferry |
| DL | Destination will be on the left |
| DR | Destination will be on the right |

## Other navigation information to track

| Data family | Fields / examples | Ride-it priority and availability |
|---|---|---|
| Maneuver | Current and next step, exact maneuver type, turn distance, NOW, full text, road name, road number/reference, towards destination | Primary; parse evidence only. |
| Roundabout | Exit ordinal, actual relative turn, clockwise/counterclockwise, entry/exit, intersection path | Primary; never equate 2nd exit with straight. |
| Lane guidance | Lane count, permitted and recommended directions, lane diagram | Secondary; limited notification text, actual lane details depend on route engine. |
| Route geometry | Route segment/leg/step, polyline, position, route-up bearing, route changes and alternatives | Primary; not exposed by the current standalone Maps notification. Actual route mode provides its own route. |
| Journey summary | Total route distance, remaining distance to next/final destination, duration, ETA, origin, destination, intermediate stops | Primary/secondary; missing Google distance must remain unknown. |
| Position | GPS location, heading/course, accuracy, speed, snapped position, navigation freshness | Primary for matching and reliability. Phone GPS independent of Maps notifications. |
| Road type | Highway ramp, expressway exit, fork, merge, flyover, underpass, service road, tunnel, bridge, ferry, road-name change | Primary only when it changes the next action. |
| Navigation lifecycle | Idle, depart/head N/NE/E/SE/S/SW/W/NW, preview, active, upcoming turn, near/now, pause, route recalculation, GPS lost, arrival, cancelled | Primary; distinguish live state and LAST. |
| Traffic and advisories | Congestion, crashes, roadworks, lane or road closure, obstruction, alternate faster route, applicable incident notices | Later; only where explicitly supplied, availability differs by region. |
| Speed and route restrictions | Current speed, speed limit, road restrictions, tolls/fees, vehicle routing rules, speed alerts if supported | Later; no guessed limits or alerts. GPS speed already independent. |
| Route preferences | Motorcycle/car/walking/cycling, avoid tolls/highways/ferries, alternative routes, offline maps | Phone UI; no need to clutter OLED. |
| App interaction | Voice prompts, mute, route preview/swipe, recenter, add/skip stops, share destination | Phone UI; preview is not live turn evidence. |
| Device reliability | BLE state, route data timeout, power restart, battery, stale source, connectivity, map availability | Status page; fail safely. |

## Field acceptance rules

- Confirmed next-turn distance and journey remaining distance are different fields; never substitute one for the other.
- If a roundabout ordinal is known but direction is not, show that ordinal and a generic roundabout. A direction is not determined by exit order alone.
- Explicit straight/left/right roundabout instructions and sparse actual route vertices have host tests; keep unknown if insufficient evidence.
- A previous maneuver during a temporary gap is historical only; never carry old NOW/NEAR, live distances, or a live map.
- Google turn mode has no authoritative route polyline. A route calculated by OsmAnd is its own independent route and should be selected as the authoritative navigation source.
- Actual route geometry appears only with a valid matched route. Verify data on a parked test before a supervised real ride.

## Official references
- https://developers.google.com/maps/documentation/navigation/android-sdk/reference/com/google/android/libraries/mapsplatform/turnbyturn/model/Maneuver
- https://developers.google.com/maps/documentation/navigation/android-sdk/reference/com/google/android/libraries/mapsplatform/turnbyturn/model/StepInfo
- https://developers.google.com/maps/documentation/navigation/android-sdk/reference/com/google/android/libraries/mapsplatform/turnbyturn/model/NavInfo
- https://developers.google.com/maps/documentation/routes/reference/rest/v2/TopLevel/computeRoutes
- https://developers.google.com/maps/documentation/navigation/android-sdk/reference/com/google/android/libraries/navigation/Navigator
- https://support.google.com/maps/answer/3273406
- https://osmand.net/docs/user/navigation/routing/osmand-routing/
