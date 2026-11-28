-- Token bucket, executed INSIDE Redis (see RedisRateLimiter.java).
--
-- Why a Lua script? "read tokens → decide → write tokens" must happen as ONE step. Redis runs a
-- script atomically: no other command (from any server instance) can run in the middle, so two
-- app instances can never both take the last token. Doing GET then SET from Java would have a
-- race condition between the two calls.
--
-- KEYS[1] = the user's bucket key, e.g. "pg:rl:42"
-- ARGV[1] = capacity (requests per minute)
-- Returns { allowed (1 or 0), milliseconds to wait for the next token }

local capacity = tonumber(ARGV[1])
local rate = capacity / 60000.0                 -- tokens per millisecond

-- Use REDIS's clock, not each app server's: all instances then agree on "now",
-- even if their system clocks drift apart.
local t = redis.call('TIME')                    -- { seconds, microseconds }
local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)

local data = redis.call('HMGET', KEYS[1], 'tokens', 'ts')
local tokens = tonumber(data[1])
local ts = tonumber(data[2])
if tokens == nil then                            -- first request: start with a full bucket
  tokens = capacity
  ts = now
end

tokens = math.min(capacity, tokens + math.max(0, now - ts) * rate)   -- refill

local allowed = 0
local wait = 0
if tokens >= 1 then
  tokens = tokens - 1
  allowed = 1
else
  wait = math.ceil((1 - tokens) / rate)
end

redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'ts', tostring(now))
redis.call('PEXPIRE', KEYS[1], 120000)           -- idle buckets disappear after 2 minutes
return { allowed, wait }
