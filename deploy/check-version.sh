#!/bin/sh
# Prints number=1.2.3 for the tag v1.2.3, if the project and the pull request check have the same version.
set -eu
tag=$1
number=${tag#v}

fail() {
  echo "$1" >&2
  exit 1
}

echo "$number" | grep -Eqx '[0-9]+\.[0-9]+\.[0-9]+' || fail "A release tag looks like v1.2.3, not $tag"
for pom in pom.xml core/pom.xml gateway/pom.xml cli/pom.xml; do
  grep -A1 '<artifactId>gatelyst</artifactId>' "$pom" | grep -qF "<version>$number</version>" \
    || fail "$pom does not have version $number"
done
grep -qxF "  image: docker://ghcr.io/vivenn/gatelyst-cli:$number" action.yml || fail "action.yml does not use version $number"
echo "number=$number"
