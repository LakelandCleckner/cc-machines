-- machines: lists every block on this computer's network that the CC Machines add-on can control,
-- with its on/off state, progress and energy.  Usage: machines [name]  (a name shows all its functions and status)
local kinds = { "enderio_machine", "mi_machine", "mgu_machine", "ars_nouveau", "rftools_machine", "xnet", "supplementaries", "powah_machine" }
local function has(t, v) for _, x in ipairs(t) do if x == v then return true end end end
local one = ...
if one then
  if not peripheral.isPresent(one) then printError("Nothing called " .. one) return end
  local m = peripheral.getMethods(one) table.sort(m)
  print(table.concat({ peripheral.getType(one) }, ", ")) print(table.concat(m, "  "))
  if has(m, "getStatus") then textutils.pagedPrint(textutils.serialise(peripheral.call(one, "getStatus"), { allow_repetitions = true })) end
  return
end
local n = 0
for _, name in ipairs(peripheral.getNames()) do
  local types, kind = { peripheral.getType(name) }
  for _, k in ipairs(kinds) do if has(types, k) then kind = k end end
  if kind then
    n = n + 1
    local line, methods = name, peripheral.getMethods(name)
    if has(methods, "isEnabled") then local ok, on = pcall(peripheral.call, name, "isEnabled") if ok then line = line .. (on and "  on" or "  OFF") end end
    if has(methods, "getStatus") then
      local ok, s = pcall(peripheral.call, name, "getStatus")
      if ok then
        if type(s.progress) == "number" and s.progress > 0 then line = line .. ("  %d%%"):format(s.progress * 100) end
        if type(s.energy) == "table" and s.energy.stored then line = line .. ("  %s/%s"):format(s.energy.stored, s.energy.capacity) end
      end
    end
    print(line)
  end
end
print(n == 0 and "No controllable blocks found on this network" or n .. " blocks. machines <name> shows one in detail")
