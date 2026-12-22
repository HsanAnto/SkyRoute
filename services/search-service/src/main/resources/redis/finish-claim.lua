-- Ends the lookup of one booking link (BR5.3, BR5.6, BR5.10).
-- A holder that comes late changes nothing of a newer search nor of the claim of another press.
--
-- KEYS[1]  the stored search
-- KEYS[2]  the stored link of the offer
-- KEYS[3]  the claim of the offer
-- ARGV[1]  storingId of the search the lookup was for; the stored search begins with its own
-- ARGV[2]  the press that ends it
-- ARGV[3]  the link to store; empty when there is none to store
-- ARGV[4]  when the link ends, together with its search, in milliseconds since 1970
-- ARGV[5]  the claim that says how it ended; empty to remove it, because the stored link answers now
-- ARGV[6]  how long that claim lives, in milliseconds
-- ARGV[7]  '1' to discard the stored search, because the provider no longer knows the offer

if ARGV[3] ~= '' or ARGV[7] == '1' then
  -- Only the first characters are read: the search itself can have 1 MB.
  local same = redis.call('GETRANGE', KEYS[1], 0, #ARGV[1] - 1) == ARGV[1]
  if same and ARGV[3] ~= '' then
    redis.call('SET', KEYS[2], ARGV[3], 'PXAT', ARGV[4])
  end
  if same and ARGV[7] == '1' then
    redis.call('DEL', KEYS[1])
  end
end

local claim = redis.call('GET', KEYS[3])
if claim and cjson.decode(claim)['holder'] == ARGV[2] then
  if ARGV[5] == '' then
    redis.call('DEL', KEYS[3])
  else
    redis.call('SET', KEYS[3], ARGV[5], 'PX', ARGV[6])
  end
end
return 'OK'
