# Daily, weekly and monthly reports

Turns the gateway's log into a web page: requests, failures, speed for each route, the busiest addresses, possible
attacks, and what changed since the time before. It is a separate program, so no part of it runs inside the gateway.

```sh
java -jar cli/target/gatelyst-cli.jar report reports gateway.log
docker logs <container> | java -jar cli/target/gatelyst-cli.jar report reports -
java -jar cli/target/gatelyst-cli.jar report reports --period=week
```

The folder `reports` keeps one small file for each day, so you can delete the log and still create reports. `--period`
is `day`, `week` (7 days) or `month` (30 days). The report ends on the newest day, or on the one you choose with
`--day=2026-12-28`. Days start at midnight in your time zone, or in the one you name with `--zone=Europe/Berlin`.

- **Several logs for one day:** name them all in one command. Separate runs are not added together: the one with the
  most requests is kept.
- **Privacy:** the files contain client addresses, so only your user can read them. Delete old ones yourself.
- **Busiest addresses:** the daily files keep the 100 busiest of each day, so an address that is quiet on most days can
  have a number that is too low in a weekly or monthly report.
- **What counts as failed:** answers with a status of 500 or above. Refused requests, such as a missing login, have
  their own table.

## Several gateways, one report

If you run several copies of the gateway, let them store the request log in one Redis. The console log stays as it is.

```sh
export GATELYST_LOG_REDIS_URI=redis://redis:6379       # for each gateway, and for the report
java -jar cli/target/gatelyst-cli.jar report reports redis
```

- **Requests never wait for Redis.** While it is unreachable, about 8,000 lines wait in the memory of each gateway. After
  that, new ones are dropped and counted. If a gateway crashes, the lines it had not sent yet are lost.
- **Set the size for a full day.** Redis keeps the newest 250,000 requests of all gateways together, and older ones make
  room. Raise `gatelyst.log-redis-max-lines` if you have more in a day. The report says how far back Redis goes.
- **Redis needs the memory.** If the same Redis shares your rate limits and runs out of memory, those are affected too.
  Redis also loses the log when it restarts, unless you let it save to disk.
- **Privacy:** the log contains client addresses. Protect Redis with a password and use `rediss://` outside your private
  network. To delete the log, run `redis-cli DEL gatelyst:requests`.

## Possible attacks

The report looks for five patterns and says how sure it is. It always names a harmless reason too, and it never blocks
anyone.

| Pattern | Worth a look | Very likely |
|---|---|---|
| Password guessing from one address | 20 refused logins in a day, and over three times as many as successful ones | 100 in one hour, and over ten times as many |
| Password guessing from many addresses | 200 refused logins from 50 addresses, and over three times as many as successful ones | |
| Search for weak spots | 30 different paths that do not exist | 3 paths that only such searches use, such as `/.env` and `/wp-login.php` |
| A private file open to everyone | A successful answer for a path such as `/.env` or `/.git/` | |
| Kept going over the rate limit | 1,000 requests over the limit in a day | |

- **Someone forgot a password:** a few refused logins are not reported, and neither is an office where most logins work.
- **What it cannot see:** user names, because they are not in the log. Slow guessing stays below the limits, and so does
  an attacker who also logs in successfully many times.
- **What counts as a login:** a `POST` to a path that ends in `login`, `signin`, `sign-in`, `logon`, `authenticate`,
  `otp` or `mfa`.
- **How good are the limits?** We chose them by judgement and tested them with made-up traffic, not with real attacks.

## Let an AI explain the report

With your own API key, an AI writes a short summary and possible improvements at the top of the page:

```sh
export ANTHROPIC_API_KEY=...
java -jar cli/target/gatelyst-cli.jar report reports gateway.log --period=week --ai=anthropic
```

The options are the same as for [your routes](check.md#ask-an-ai-as-well).

- **What is sent:** one request with the calculated numbers. Addresses and route names are replaced by "client 1" and
  "route 1", and the log itself is never sent.
- **What the AI does not decide:** it calculates nothing and does not judge attacks. The numbers and the security part
  come from fixed rules.
- **Made-up numbers:** the page points out every number that the AI was not given. It cannot notice a real number in the
  wrong place, so compare with the tables. The suggested improvements are not checked, because they can contain new
  values.
- **If the AI does not answer,** you still get the report without the summary.

**How good is it?** On 29 December 2026 we gave `gemini-3.5-flash-lite` four made-up situations, twice each. It described
the failing service and the password guessing both times, raised no false alarm about a quiet day or forgotten passwords,
and made up no numbers. It missed a slower service in one of two answers. We had improved the instructions on the same
situations, so expect less on your own traffic. Other models have not been measured.
