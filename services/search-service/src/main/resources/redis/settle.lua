-- Gives a reserved call back, and counts it as failed when it was (BR5.4, BR5.5, BR5.7).
-- A call that stays counted needs no script.
--
-- KEYS[1]  the hash quota:{provider}
-- ARGV[1]  the failed field of the day of the reservation, also when midnight has passed;
--          empty when the call did not fail
-- ARGV[2]  and the following: the fields the reservation increased
--
-- A field that is missing or already 0 is not reduced.

for i = 2, #ARGV do
  local used = tonumber(redis.call('HGET', KEYS[1], ARGV[i]) or '0')
  if used > 0 then
    redis.call('HINCRBY', KEYS[1], ARGV[i], -1)
  end
end
if ARGV[1] ~= '' then
  redis.call('HINCRBY', KEYS[1], ARGV[1], 1)
end
return 'OK'
