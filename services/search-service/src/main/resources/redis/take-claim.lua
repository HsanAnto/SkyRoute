-- Gives the lookup of one booking link to exactly one press (BR5.3).
-- Redis runs a script without interruption, so two presses can never both find the claim free.
--
-- KEYS[1]  the stored link of the offer
-- KEYS[2]  the claim of the offer
-- ARGV[1]  storingId of the search the press has read; a stored link begins with the one it belongs to
-- ARGV[2]  the claim to set: running, held by this press
-- ARGV[3]  how long the claim lives, in milliseconds, when its holder never ends it
--
-- Answers nothing when the claim was taken. Otherwise answers the link and the claim that are there; one of them is
-- empty.

local link = redis.call('GET', KEYS[1])
if link and string.sub(link, 1, #ARGV[1]) == ARGV[1] then
  return { link, '' }
end
local claim = redis.call('GET', KEYS[2])
if claim then
  return { '', claim }
end
redis.call('SET', KEYS[2], ARGV[2], 'PX', ARGV[3])
return {}
