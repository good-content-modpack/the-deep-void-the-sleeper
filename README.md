# The Deep Void: The Sleeper

Standalone Forge 1.20.1 mod for Good Content. Requires matching client and server installations, The Deep Void, Death's Door: Injuries & Treatment and Scout Your Spawn and their dependencies. Tested against Forge 47.4.29 / Java 17. The client body-render hook depends on Death's Door 1.0.0's renderer and MixinExtras; recheck it when changing that provider.

## World safety

Gameplay defaults **off**. `enabled = true` in `<world>/serverconfig/the_sleeper-server.toml` opts that world into lethal encounters and permanent excavation. Use a disposable copy only until integration is qualified. Before deployment, stop the server and back up the whole world including player data, configs and dimensions, plus the matching pack. A player can lead the Sleeper through another player's base. Normal drops can despawn, burn or be picked up; drops aren't escrow.

To stop encounters, shut down cleanly, set `enabled = false` and restart with the same JAR installed. Verify returning players are free of the grip. This keeps the registered entity and damage type available and the recovery hook active. **Disabling cannot restore blocks or items.** To undo damage restore the consistent pre-change backup with the server stopped, preserving the current save separately. Do not merge player inventories across snapshots.

## Encounter

The server stages a single shared encounter in `the_deep_void:deep_void` for survival/adventure visitors. The server reads `wakeDelaySeconds` once per new encounter. `0` (mod default) randomizes the delay to 1,200–1,800 ticks. The trailer pack sets `20` for 400 ticks before rising. Set the same key in an existing recording world's serverconfig while stopped; editing defaultconfigs alone won't override that file. The giant is a client rig, not a health bar or a persistent mob. Nearby swings and moving player projectiles use approximate foot/torso volumes for attention, not per-bone collision. The nearest player is normally hunted; provocation can wake it early and briefly draw attention. Once windup begins, the Sleeper follows the same visitor through excavation and all 40 ticks of the reach. Moving the shaft does not restart the windup. Moving 100 blocks from the attack origin cancels that attempt, not the hunt. The hand tracks at up to one block per tick and still needs contact and a clear lift path.

The hand excavates a 3×3 shaft above the target, up to four direct breaks and 96 cells scanned per tick. No depth cutoff or interest timeout. Forge break permissions, harvestability, unbreakable blocks, protected tags, unloaded borders and gamerules can prevent a cut. It retries rather than bypassing protections. The cap doesn't bound secondary updates, mod callbacks, dropped entities or chunk generation time.

A non-saving passenger mount lifts the victim up to 28 blocks. Bites double from 16 to 4,096 through ordinary damage handling. A sustained veto eventually releases the player without ending pursuit. Only a confirmed Death's Door final death from that bite leads to cosmetic feeding. No changes to inventory retention, free camera, death site or respawn rules. The server slows pursuit temporarily after feeding.

The Sleeper has no eyes or projecting nose, just two narrow nostril slits. During feeding it holds the double from the side, faces it for 22 ticks, turns to the victim’s spectator viewpoint over two ticks, then lifts its head and flares its nostrils twice before settling back to swallow. Other clients use the victim’s replicated eye position if visible, otherwise the last lift position. This is a visual cue, not a scent mechanic. Only the disposable fixture moves the spectator for screenshot comparisons.

## Local verification

From this directory with the workspace's ForgeGradle caches and provider JARs:

```sh
./gradlew --offline --max-workers 3 clean test jar fixtureJar
python3 check.py                     # randomized mod default
SLEEPER_TRAILER=1 python3 check.py   # pack defaultconfigs, expects 400 ticks
```

Runtime artifact: `build/libs/the-deep-void-the-sleeper-0.1.0.jar`. **Never distribute the `-fixture-only.jar`**: it manipulates onboarding, terrain, inventory and game rules in the test world. The Python runner uses the workspace's cached Forge libraries, PortableMC, Xvfb, Mesa and pinned mods (see `check.py` for paths and overrides). It starts a new loopback server and two clients in `run/check-*`, then restarts the same disposable world with encounters disabled. Logs and potentially disturbing screenshots stay there; no image viewer is launched.

This isolated fixture uses peaceful difficulty, no mob spawning and keepInventory. It does not qualify the complete pack, overlapping enemies, all machine drops, long shafts, abrupt process loss, live dimension transfers or arbitrary player bases. Confirm those separately before integration. A clean stop during a lift is not a crash test.
