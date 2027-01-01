// Copyright (C) 2027 Launcher3QuickStep build tooling
// SPDX-License-Identifier: Apache-2.0
//
// This file is installed as an opt-in Soong singleton by the Launcher3QuickStep
// build driver. It exports the dependency graph after Soong has resolved module
// variants and direct dependency edges; it does not alter Soong's graph semantics.

package android

import (
	"encoding/json"
	"sort"
	"strings"
)

const (
	quickstepGraphExportEnv = "LAUNCHER3QUICKSTEP_EXPORT_GRAPH"
	quickstepGraphTarget    = "Launcher3QuickStep"
	quickstepGraphPhony     = "launcher3quickstep-module-graph"
)

var quickstepGraphPackage = NewPackageContext("android/soong/launcher3quickstep_graph")

type quickstepGraphModule struct {
	Name         string   `json:"name"`
	Dir          string   `json:"path"`
	SubDir       string   `json:"variant"`
	Type         string   `json:"module_type"`
	Dependencies []string `json:"dependencies"`
}

type quickstepGraphOutput struct {
	SchemaVersion int                    `json:"schema_version"`
	Target        string                 `json:"target"`
	TargetModules []string               `json:"target_modules"`
	ModuleCount   int                    `json:"module_count"`
	Modules       []quickstepGraphModule `json:"modules"`
	ModulePaths   []string               `json:"module_paths"`
	SourcePaths   []string               `json:"source_paths"`
	Unresolved    []string               `json:"unresolved_dependencies"`
}

func init() {
	RegisterSingletonType("launcher3quickstep_graph", launcher3QuickstepGraphSingleton)
}

func launcher3QuickstepGraphSingleton() Singleton {
	return &quickstepGraphSingleton{}
}

type quickstepGraphSingleton struct{}

func quickstepGraphKey(ctx SingletonContext, module Module) string {
	return strings.Join([]string{
		ctx.ModuleDir(module),
		ctx.ModuleName(module),
		ctx.ModuleSubDir(module),
		ctx.ModuleType(module),
	}, "|")
}

func (s *quickstepGraphSingleton) GenerateBuildActions(ctx SingletonContext) {
	if !ctx.Config().IsEnvTrue(quickstepGraphExportEnv) {
		return
	}

	targets := []Module{}
	ctx.VisitAllModules(func(module Module) {
		if ctx.ModuleName(module) == quickstepGraphTarget {
			targets = append(targets, module)
		}
	})
	if len(targets) == 0 {
		ctx.Errorf("target %q was not found while exporting its Soong graph", quickstepGraphTarget)
		return
	}

	records := map[string]quickstepGraphModule{}
	targetKeys := []string{}
	var visit func(Module)
	visit = func(module Module) {
		key := quickstepGraphKey(ctx, module)
		if _, exists := records[key]; exists {
			return
		}
		record := quickstepGraphModule{
			Name:   ctx.ModuleName(module),
			Dir:    ctx.ModuleDir(module),
			SubDir: ctx.ModuleSubDir(module),
			Type:   ctx.ModuleType(module),
		}
		records[key] = record

		dependencies := []string{}
		ctx.VisitDirectDeps(module, func(dependency Module) {
			dependencyKey := quickstepGraphKey(ctx, dependency)
			dependencies = append(dependencies, dependencyKey)
			visit(dependency)
		})
		sort.Strings(dependencies)
		record.Dependencies = dependencies
		records[key] = record
	}

	for _, target := range targets {
		key := quickstepGraphKey(ctx, target)
		targetKeys = append(targetKeys, key)
		visit(target)
	}
	sort.Strings(targetKeys)

	keys := make([]string, 0, len(records))
	modulePaths := map[string]bool{}
	for key, record := range records {
		keys = append(keys, key)
		if record.Dir != "" && record.Dir != "." {
			modulePaths[record.Dir] = true
		}
	}
	sort.Strings(keys)
	paths := make([]string, 0, len(modulePaths))
	for path := range modulePaths {
		paths = append(paths, path)
	}
	sort.Strings(paths)

	modules := make([]quickstepGraphModule, 0, len(keys))
	for _, key := range keys {
		modules = append(modules, records[key])
	}
	outputData := quickstepGraphOutput{
		SchemaVersion: 1,
		Target:        quickstepGraphTarget,
		TargetModules: targetKeys,
		ModuleCount:   len(modules),
		Modules:       modules,
		ModulePaths:   paths,
		SourcePaths:   []string{},
		Unresolved:    []string{},
	}
	encoded, err := json.MarshalIndent(outputData, "", "  ")
	if err != nil {
		ctx.Errorf("failed to encode %s dependency graph: %s", quickstepGraphTarget, err)
		return
	}

	output := PathForOutput(ctx, "launcher3quickstep", "module-graph.json")
	if err := WriteFileToOutputDir(output, encoded, 0666); err != nil {
		ctx.Errorf("failed to write %s dependency graph: %s", quickstepGraphTarget, err)
		return
	}
	ctx.Build(quickstepGraphPackage, BuildParams{
		Rule:   Touch,
		Output: output,
	})
	ctx.Phony(quickstepGraphPhony, output)
}
