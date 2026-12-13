# `:core` namespace
## Role
Shared device communication under the [project](../AGENTS.md).
## Entry points
Public API is owned by [network](network/AGENTS.md).
## Dependencies
This namespace aggregates :core:network and has no runtime dependencies.
## Rules
Place sources and dependencies in leaf modules.
## Verification
Run ./gradlew :core:verifyWeftAgents.
