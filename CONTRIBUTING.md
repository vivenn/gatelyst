# Contributing to Gatelyst

Thanks for helping. Bug reports, documentation fixes and code are all welcome.

## Before you start

- **Small fix?** Open a pull request directly.
- **New feature or a change in behaviour?** Open an issue first, so we can agree on it before you spend time.
- **Security problem?** Do not open an issue. Follow [SECURITY.md](SECURITY.md).

## Build and test

You need Java 25 and Maven:

```sh
mvn verify
```

Or only Docker:

```sh
docker run --rm -v "$PWD":/app -w /app maven:3-eclipse-temurin-25 mvn verify
```

To run one test class while you work:

```sh
mvn test -pl gateway -am -Dtest=LoginTest -Dsurefire.failIfNoSpecifiedTests=false
```

The tests start the real gateway with a local upstream and a local login provider. They need no internet
access or accounts, apart from Maven downloading libraries the first time.

## Where things are

| Folder | What belongs there |
|---|---|
| `core/.../config` | The configuration format. No Spring in `core` |
| `core/.../review` | The rules that find unsafe routes |
| `cli` | The `check` command and the AI review |
| `cli/.../report` | The `report` command: reading logs, daily files, possible attacks and the page |
| `deploy` | Monitoring, and scripts for the images and releases |
| `gateway/.../config` | Settings, and loading the routes file |
| `gateway/.../routing` | Turning the configuration into live routes |
| `gateway/.../security` | Login checks and client addresses |
| `gateway/.../traffic` | Rate limits, circuit breaker and warm-up |
| `gateway/.../observability` | Tracing, and where the log goes |
| `gateway/.../web` | Errors, access log, metrics and blocked paths |

## Add a review rule

1. Write a small class in `core/.../review/rules`. `LongTimeoutRule` is a good one to copy.
2. Give it the next free `GL` number and add it to `StandardRules`.
3. Add lines to `StandardRulesTest`: some routes it must report, and similar ones it must leave alone.
4. Add it to the table in [docs/check.md](docs/check.md).

A rule must not use the network, and it should stay silent when it is not sure. People stop reading reports that
are often wrong.

## Measure the AI review

`cli/src/test/resources/ai-cases.yml` has 30 setups with known answers. After you change the instructions in
`AiReviewer`, compare the score before and after. This makes 30 calls that your provider bills to you, so it only runs
when you set the options to test with:

```sh
GATELYST_AI_SCORE="--ai=anthropic" mvn test -pl cli -am -Dtest=AiScoreTest -Dsurefire.failIfNoSpecifiedTests=false
```

## Test the images

```sh
docker build -t gatelyst . && docker build -t gatelyst-cli --target cli .
sh deploy/test-images.sh gatelyst gatelyst-cli
```

## Release a version

For maintainers. Nothing is published before all tests and both images have passed.

1. Set the version in every `pom.xml`: `mvn versions:set -DnewVersion=0.1.0 -DgenerateBackupPoms=false`
2. Set the same version in `action.yml`, `docs/check.md` and `docs/running.md`.
3. Merge that, then tag it: `git tag v0.1.0 && git push origin v0.1.0`

The `Release` workflow refuses a tag that does not match, and publishes both images for amd64 and arm64.

## Rules for code

- **Never block a request thread.** No `block()`, file access or slow work while handling a request.
- **Fail closed.** If something is missing or unclear, refuse the request.
- **Never log secrets.** That includes tokens, headers, query strings and request bodies.
- **Keep classes small,** with one job each and names that say what they do.
- **Comment only the reason** when the code cannot show it.
- The build treats compiler warnings as errors.

## Pull requests

- Keep each pull request to one change.
- Add a test that fails without your change.
- If you claim something is faster, include how you measured it.
- Update the README or the pages in `docs` when users will notice the change.
- Write commit messages as a short instruction, such as "Refuse requests with two Authorization headers".

By contributing, you agree that your work is licensed under the [MIT License](LICENSE).
Please also follow our [Code of Conduct](CODE_OF_CONDUCT.md).
