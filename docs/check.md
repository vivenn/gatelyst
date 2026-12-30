# Check your routes

This command finds unsafe settings and says how to fix them. It sends nothing anywhere, unless you ask for the AI
review below:

```sh
java -jar cli/target/gatelyst-cli.jar check gatelyst.yml
```

```
HIGH   GL001  route "admin-api"
  /api/admin/** looks like an admin path, but anyone can open it
  Fix: auth: JWT
```

| Rule | Urgency | Finds |
|---|---|---|
| GL001 | high | An admin path that anyone can open |
| GL002 | high | A public route that matches every path |
| GL003 | high or medium | A route that is never used, because an earlier one takes its requests |
| GL004 | high or medium | A service outside your private network that is called without encryption |
| GL005 | high | An upstream that hands out the passwords of your cloud server |
| GL006 | high | A login path without a rate limit |
| GL007 | medium | Any other public route without a rate limit |
| GL008 | low | A timeout above 30 seconds |
| GL009 | low | A rate limit above 100 requests a second for one client |
| GL010 | low | An upstream on the same machine, which in a container is the gateway itself |

Without Java, use the image with the same commands. `/work` is the folder it reads from:

```sh
docker build -t gatelyst-cli --target cli .
docker run --rm -v "$PWD":/work gatelyst-cli check gatelyst.yml
docker logs <container> | docker run --rm -i --user "$(id -u)" -v "$PWD":/work gatelyst-cli report reports -
```

The exit code is 0 when all is well, 1 when something of high urgency was found, and 2 when the file could not be
checked, so it works in build scripts. Choose another level with `--fail-on=medium`, `low` or `never`.

The rules only know the routes file. They cannot tell whether a path that sounds harmless shows private data.

## In every pull request

Add this to `.github/workflows/gatelyst.yml` in the project that holds your routes file. A pull request with an unsafe
route then fails. This works from the first release on; until then, there is no published image.

```yaml
name: Gatelyst
on: pull_request
permissions:
  contents: read
jobs:
  routes:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
      - uses: vivenn/gatelyst@v0.1.0
        with:
          file: gatelyst.yml
          fail-on: high
```

## Ask an AI as well

An AI can notice what fixed rules cannot, such as a public path whose name suggests private data. You bring your own
API key, and your provider bills you for each review:

```sh
export ANTHROPIC_API_KEY=...
java -jar cli/target/gatelyst-cli.jar check gatelyst.yml --ai=anthropic
```

| Option | Meaning |
|---|---|
| `--ai=anthropic` | Uses `ANTHROPIC_API_KEY`, and the model `claude-opus-5-6` unless you choose another |
| `--ai=openai` | Uses `OPENAI_API_KEY`. Needs `--ai-model` |
| `--ai-model=...` | The model to ask |
| `--ai-url=...` | Another service with the same request format, such as Bifrost or Ollama. If the key is set, it is sent there |

- **What is sent:** the settings of your routes, including the addresses of your services, and what the rules found.
  Route ids, comments in the file and your login settings are not sent. Without `--ai`, nothing is sent.
- **What it can do:** give advice. It cannot change your routes, hide what the rules found or change the exit code,
  even if someone hides instructions for the AI in a path.
- **What to expect:** advice can be wrong, or differ from one run to the next, so check a fix before you use it. If the
  AI does not answer, you still get the result of the rules.

**How good is it?** We test it on [30 made-up setups](../cli/src/test/resources/ai-cases.yml) in which the fixed rules find
nothing. On 29 December 2026, `gemini-3.5-flash-lite` found all 21 problems and raised one false alarm. That was a
single run, and we had improved the instructions after seeing what the same setups showed us, so expect less on your
own routes. In one case it found the right problem but suggested a fix that would have opened a database tool to
everyone. The report now adds a warning when a fix sounds as if it could let more
people in, but it can miss one. Other models have not been measured.
