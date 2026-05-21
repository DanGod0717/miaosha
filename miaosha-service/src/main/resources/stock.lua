-- KEYS[1] = stock key, KEYS[2] = soldout key
-- ARGV[1] = num
if redis.call('exists', KEYS[2]) == 1 then
    return -1
end

local stock = tonumber(redis.call('get', KEYS[1]) or "0")
local num = tonumber(ARGV[1])

if stock < num then
  redis.call('set', KEYS[2], 1)
  return 0
end

redis.call('decrby', KEYS[1], num)
return 1