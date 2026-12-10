SERVICES := account-service payments-service loan-service
# `make test SERVICE=loan-service` limits build/test/all to one service.
TARGETS  := $(if $(SERVICE),$(SERVICE),$(SERVICES))
JDK_OF    = $(shell sed -n 's:.*<java.version>\(.*\)</java.version>.*:\1:p' $(1)/pom.xml | head -1)
WITH_JDK  = ./scripts/with-jdk.sh $(call JDK_OF,$(1))
# Extra Maven flags for test runs. CI passes MVN_FLAGS=-Dsurefire.rerunFailingTestsCount=2.
MVN_FLAGS ?=

# The per-service build-%, test-%, contract-%, format-% and lint-% targets are pattern rules, so they must not be .PHONY.
.PHONY: all build test contract contract-all format lint setup-hooks

all: build test contract-all

build: $(addprefix build-,$(TARGETS))

test: $(addprefix test-,$(TARGETS))

# make contract SERVICE=payments-service
contract:
	@test -n "$(SERVICE)" || { echo "usage: make contract SERVICE=<$(SERVICES)>"; exit 2; }
	./scripts/contract-check.sh $(SERVICE)

contract-all: $(addprefix contract-,$(TARGETS))
	@echo "all contracts matched"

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

setup-hooks:
	git config core.hooksPath .githooks
	@echo "pre-commit hook installed (runs spotless:check on staged services)"
