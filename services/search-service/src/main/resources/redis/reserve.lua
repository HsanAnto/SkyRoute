-- Takes one call from every limit of a provider, or changes nothing (BR5.1, BR5.7).
-- Redis runs a script without interruption, so two searches can never both take the last call.
--
-- KEYS[1]  the hash quota:{provider}
-- ARGV[1]  field of the current month
-- ARGV[2]  field of the current day
-- ARGV[3]  field of the failed calls of the current day
-- ARGV[4]  cut-off of the lifetime total, of the month (5), of the day (6) and of the failed calls (7);
--          empty when the provider has no such limit
-- ARGV[8]  and the following: the month, day and failed fields to keep
--
-- Answers OK, or the name of the limit that was reached.

local keep = {}
for i = 8, #ARGV do
  keep[ARGV[i]] = true
end
local periods = { month = true, day = true, failed = true }
for _, field in ipairs(redis.call('HKEYS', KEYS[1])) do
  if periods[string.match(field, '^(%a+):')] and not keep[field] then
    redis.call('HDEL', KEYS[1], field)
  end
end

local limits = {
  { 'LIFETIME', 'lifetime', ARGV[4] },
  { 'MONTH', ARGV[1], ARGV[5] },
  { 'DAY', ARGV[2], ARGV[6] },
  { 'FAILED', ARGV[3], ARGV[7] },
}
for _, limit in ipairs(limits) do
  if limit[3] ~= '' then
    local used = tonumber(redis.call('HGET', KEYS[1], limit[2]) or '0')
    if used >= tonumber(limit[3]) then
      return limit[1]
    end
  end
end

redis.call('HINCRBY', KEYS[1], 'lifetime', 1)
redis.call('HINCRBY', KEYS[1], ARGV[1], 1)
redis.call('HINCRBY', KEYS[1], ARGV[2], 1)
return 'OK'
