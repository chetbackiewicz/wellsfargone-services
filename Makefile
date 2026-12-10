SERVICES := account-service payments-service loan-service
# `make test SERVICE=loan-service` limits build/test/all to one service.
TARGETS  := $(if $(SERVICE),$(SERVICE),$(SERVICES))
JDK_OF    = $(shell sed -n 's:.*<java.version>\(.*\)</java.version>.*:\1:p' $(1)/pom.xml | head -1)
WITH_JDK  = ./scripts/with-jdk.sh $(call JDK_OF,$(1))
# Extra Maven flags for test runs. CI passes MVN_FLAGS=-Dsurefire.rerunFailingTestsCount=2.
MVN_FLAGS ?=

# Local secrets come from .env (gitignored). Make creates it from .env.example on first use, with the
# dev password the account-service contracts authenticate with. An exported variable wins, and in CI
# (CI=true) the value must come from the environment, so .env is never created there.
ifndef ACCOUNT_SERVICE_PASSWORD
ifndef CI
-include .env
endif
endif
export ACCOUNT_SERVICE_PASSWORD

# The per-service build-%, test-%, contract-%, run-%, format-% and lint-% targets are pattern rules, so they must not be .PHONY.
.PHONY: all build test contract contract-all run format lint setup-hooks check-docs

all: build test contract-all

build: $(addprefix build-,$(TARGETS))

test: $(addprefix test-,$(TARGETS))

# make contract SERVICE=payments-service
contract:
	@test -n "$(SERVICE)" || { echo "usage: make contract SERVICE=<$(SERVICES)>"; exit 2; }
	./scripts/contract-check.sh $(SERVICE)

contract-all: $(addprefix contract-,$(TARGETS))
	@echo "all contracts matched"

# make run SERVICE=loan-service: build one service (tests skipped) and run it in the foreground on its
# usual port (server.port in application.yml) until Ctrl-C. Extra Spring arguments go in ARGS, for
# example ARGS=--server.port=9093. payments-service expects account-service on localhost:8081.
run:
	@test -n "$(SERVICE)" || { echo "usage: make run SERVICE=<$(SERVICES)> [ARGS=...]"; exit 2; }
	@$(MAKE) --no-print-directory run-$(SERVICE)

run-%: build-%
	$(call WITH_JDK,$*) java -jar $*/target/$*.jar $(ARGS)

build-%:
	$(call WITH_JDK,$*) $*/mvnw -B -q -f $*/pom.xml -DskipTests package

test-%:
	$(call WITH_JDK,$*) $*/mvnw -B -f $*/pom.xml $(MVN_FLAGS) test

contract-%:
	./scripts/contract-check.sh $*

# Rewrite sources with Spotless (google-java-format). Spotless and Checkstyle also run in every build.
format: $(addprefix format-,$(TARGETS))

lint: $(addprefix lint-,$(TARGETS))

format-%:
	$(call WITH_JDK,$*) $*/mvnw -B -q -f $*/pom.xml spotless:apply

lint-%:
	$(call WITH_JDK,$*) $*/mvnw -B -q -f $*/pom.xml spotless:check checkstyle:check

.env: .env.example
	@test ! -f $@ || { echo "$@ is older than .env.example: merge new entries by hand" >&2; exit 1; }
	@pw="$$(sed -n 's/^AUTH_PASSWORD=//p' contracts/account-service/contract.env)"; \
	  sed "s|^ACCOUNT_SERVICE_PASSWORD=.*|ACCOUNT_SERVICE_PASSWORD=$$pw|" .env.example > $@
	@echo "created .env from .env.example (local dev values)"
setup-hooks:
	git config core.hooksPath .githooks
	@echo "pre-commit hook installed (runs spotless:check on staged services)"

# Static AGENTS.md check: links and repo paths exist, documented make targets exist. CI also runs --run.
check-docs:
	python3 scripts/check-agents-md.py
