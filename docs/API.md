# CC Machines 1.1.0: Lua functions

Server-only add-on: ComputerCraft control of Ender IO, Modern Industrialization (plus Extended Industrialization and Industrialization Overdrive), Mob Grinding Utils, Ars Nouveau, RFTools, XNet, Powah and Supplementaries. Players' clients don't need it.

## Basics
- Put a computer or a wired modem against the block. The normal item, fluid and energy functions (`list`, `pushItems`, `tanks`, `getEnergy`...) still work beside these.
- Find blocks by kind: `peripheral.find("mi_machine")`. Kinds: `enderio_machine`, `mi_machine`, `mgu_machine`, `ars_nouveau`, `rftools_machine`, `xnet`, `supplementaries`, `powah_machine`. The first type is still the block id.
- `getStatus()` works on nearly every block and returns `block`, `pos` and what that block knows. Most machines also have `isEnabled()` / `setEnabled(on)`.
- A wrong argument raises an error that names the allowed values. An action the game refuses returns `{ok=false, error=...}`.
- Sides are `north south east west up down` (world directions). Slots start at 1.
- [`machines.lua`](../examples/machines.lua) lists everything on the network; `machines <name>` shows one block's functions and status.

## Ender IO: `enderio_machine`
| Function | Notes |
|---|---|
| `getStatus()` | active, progress 0-1, energy {stored, capacity, maxUse}, capacitor, states (why it's stopped), range, soul, details |
| `getRedstoneMode()` `setRedstoneMode(mode)` | always_active, active_with_signal, active_without_signal, never_active |
| `isEnabled()` `setEnabled(on)` | off = never_active. On leaves another redstone mode alone |
| `getSideModes()` `setSideMode(side, mode)` | none, push, pull, both, disabled |
| `setRange(n[, visible])` | ranged machines (vacuums, obelisks...) |
| `getMode()` `setMode(mode)` | alloy smelter: furnace, all, alloys. Powered spawner: spawn, capture |
| `moveToOutput()` `dumpOutput()` | vat |
| `getAnchor()` `setAnchor{name, icon, visible}` | travel anchor |

Capacitor bank: the same functions, for the whole connected bank.
Conduits: `getConduits()`, `setConduitConfig(conduit, side, {changes})` with the names `getConduits` shows (isExtract, isInsert, extractChannel, priority, extractRedstoneControl...). A change that would disconnect the side is refused.

## Modern Industrialization: `mi_machine`
| Function | Notes |
|---|---|
| `getStatus()` | enabled, active, progress, energy (EU), recipe, euPerTick, efficiency, temperature, fuel, tier, formed |
| `isEnabled()` `setEnabled(on)` | works without a redstone module, steam machines too. Progress is kept, and so is the setting after a restart. Blocks with nothing to stop refuse |
| `getSlots()` | every item and fluid slot: contents, lock, limit |
| `lockItemSlot(slot[, item])` `lockFluidSlot(slot[, fluid])` `setItemSlotLimit(slot, n)` | no item = unlock |
| `getOutput()` `setOutput{side, autoItems, autoFluids}` | |
| `getRecipes([search])` | {total, recipes}, 200 at most per call |
| `lockRecipe(id)` `unlockRecipe()` | locks the slots to one recipe, like the JEI button |
| `getShapes()` `setShape(line, option)` | multiblock size or coil tier |
| `getReactor()` | nuclear reactor: every hatch's fuel, temperature, neutrons, EU/t, plus the hottest one |

## Mob Grinding Utils: `mgu_machine`
- Absorption hopper: `getStatus`, `setSideMode(side, none|items|fluid)`, `setArea(x,y,z)`, `setShowArea(on)`
- Entity spawner: `isEnabled/setEnabled`, `setArea(x,y,z)` (sideways up to 2 + width upgrades, height up to 1 + height upgrades; `getStatus().area` has both limits), `setShowArea`
- XP solidifier: `isEnabled/setEnabled`, `setOutputSide(side)`. XP tap: `isEnabled/setEnabled`. Tanks: `getStatus`
- Fan and saw: `isEnabled/setEnabled`, fan `setShowArea`. Both go back to their redstone state on any block update beside them (redstone, or placing or breaking a block), so check `isEnabled()` now and then and set it again. Switching one by script doesn't disturb a fan or saw next to it.
- Redstone overrides the entity spawner too, but only when its signal changes.

## Ars Nouveau: `ars_nouveau`
- Every block: `getStatus()` (source, progress, ritual, potion, links...).
- `isEnabled/setEnabled`: brazier, wixie cauldron, drygmy, whirlisprig, potion diffuser and melder, timer turret, relays, rune, sourcelinks. Redstone uses the same flag, so a redstone change overrides it.
- Ritual brazier: `addItem(fromInventory, slot)`, `startRitual()`
- Turrets: `cast()`, timer `setInterval(ticks)`, rotating `aimAt(x,y,z)`
- Item detector: `setDetector{count, inverted, filter}` (filter "" clears)
- Storage lectern: `listItems([search])`, `pushItem(toInventory, item, count)`, `pullItem(fromInventory, slot[, count])`
- Scribe's table: `getNeeded()`

## RFTools: `rftools_machine`
- Every block: `getStatus`, `getSettings()`, `getSettingOptions()`, `setSetting(name, value)`, `getRedstoneMode/setRedstoneMode(ignored|off|on)`, `getCommands()`, `runCommand(name[, params])`
- `isEnabled/setEnabled`: RFTools has no real off switch. Off picks the redstone mode that the current signal doesn't meet, so changing the signal turns it on again.
- Dialing device: `getTransmitters()`, `getReceivers()`, `dial(transmitter, receiver[, once])`, `interrupt(transmitter)`. Acts as the player who placed it, so private receivers stay private.
- Crafter: `getRecipes()`, `setRecipe(slot, {items 1-9}[, {mode, keep}])`, `clearRecipe(slot)`
- Builder: `getBuilder()`, `setBuilder{mode, anchor, rotate, silent, support, entities, loop, wait, highlight}`, `restart()`. `getBuilder().area` is what the card in it would work on (min, max, size). `restart()` on a running job stops it; a new mode starts the job over if the builder is on
- Shield: `setComposed(on)`, `getFilters()` (change them with `runCommand("shield.addFilter", {action=0-3, type="hostile", player="", selected=-1})`, `shield.delFilter`, `shield.upFilter`, `shield.downFilter`, selected counts from 0). Spawner: `getMatter()`. Environmental controller: `getModules()`, `setPlayers{names}` (its own `env.addPlayer` fails while the list is empty). Transmitter: `getDestination()`
- Power cell and dimensional cell: `getNetwork()`, `getSideModes()`, `setSideMode(side, none|input|output)`
- Storage scanner: `getInventories()`, `setRoutable(pos, on)`, `listItems([search])`, `pushItem(to, item, count)`, `pullItem(from, slot[, count])`

## XNet: `xnet`
The controller must touch a connector (XNet's own rule).
- `getConnectedBlocks()`, `getChannelTypes()`, `getChannels()`, `nameConnector(block, name)`
- `createChannel(n, type[, name])`, `removeChannel(n)`, `setChannel(n, {enabled, name, settings})`
- `setConnector(n, block[, settings])`, `removeConnector(n, block)`. `block` is an entry of `getConnectedBlocks()`.
- Setting names are those in `getChannels()`, for example `{itemMode="EXT", stackMode="STACK", flt0="minecraft:diamond"}`; a filter of "" clears it, and "" also clears priority, count, extractAmount, rate and minmax. Fluid filter: `flt`, a filled bucket. Logic: `sensors` (the whole list of 4) and `output` (the whole table). Unknown names and values are refused, and settings that need an advanced connector need one here too.
- Connector: `getSides()`, `setSide(side, on)`

## Supplementaries: `supplementaries`
Blackboard `getPixels/setPixels/setPixel(x,y,colour)/clear/setGlowing`, way sign `getSigns/setSignText(top|bottom, text)/pointSignAt(which,x,z)`, doormat `getText/setText(line, text)`, faucet `isOpen/setOpen`, pulley `wind(down)`, turn table `setReversed`, jar and hourglass `getStatus`. The speaker block and cannon have their own support already.

## Powah: `powah_machine` (1.1.0)
Advanced Peripherals only reads Powah (and sets ender cell channels). These add the controls. Slots count from 1. Works on the reactor (any block of it, or its core), furnator, magmator, thermo generator, solar panel, energy cell, ender cell and gate, cable, orb, rod, discharger, hopper and player transmitter.
- `getStatus()`: `block, tier, pos, allowed, enabled, redstoneMode, redstoneSignal, energy{stored,capacity}, items, tank, active, generation, maxGeneration`, plus per block: reactor `built, temperature (0-1000), fuel/carbon/redstone/solidCoolant{amount,max}, fuelPerTick, saveFuel`; furnator `fuel`; thermo `heat`; solar `canSeeSky, daylight, lensOfEnder`; ender `channel (from 0), maxChannels, owner`; rod `linked, orb`; orb `recipe, making, progress, energyNeeded, rods, rodEnergy`
- `isEnabled/setEnabled(on)`: a real off switch, saved with the block. Not on the orb and rods.
- `getRedstoneMode/setRedstoneMode(ignored|on|off)`
- `getSideOptions()`, `getSideModes()`, `setSideMode(side, all|extract|receive|none)`: only the modes the block has
- Reactor `setSaveFuel(on)`: Powah's Auto Mode (stops when full, resumes at 70%)
- Ender cell and gate `setEnderChannel(n)` (from 0), `getEnderChannels()`
- `getFuels()`: `reactorFuel, solidCoolant, coolant, magmatorFuel` of the installed pack
- Orb `getRecipes([search])`: `{total, recipes = {{id, output, energy, inputs = {{items, count}}}}}`. Inputs can't be taken out again by scripts, so check for all of them first.
