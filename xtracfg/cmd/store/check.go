package store

import (
	"errors"
	"fmt"
	"os"
	"strconv"
	"strings"

	"github.com/interactive-instruments/xtraplatform-cli/libxtracfg/go/xtracfg"
	"github.com/interactive-instruments/xtraplatform-cli/xtracfg/util"
	"github.com/spf13/cobra"
	"github.com/spf13/pflag"
)

var ignoreRedundant *bool

// CheckCmd represents the check command
func CheckCmd(store xtracfg.Store, name string, verbose *bool, debug *bool) *cobra.Command {
	check := &cobra.Command{
		Use:   "check",
		Short: "Check the store source",
		Long: `Check the store source
Executes all subcommands in order, see the subcommand help for details.`,
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, args []string) error {
			if *debug {
				fmt.Fprint(os.Stdout, "Checking store source: ", store.Label(), "\n")
			}
			results, err := store.Handle(map[string]interface{}{"ignoreRedundant": strconv.FormatBool(*ignoreRedundant)}, "check")

			util.PrintResults(results, err)

			printFix(cmd, args, results, err)

			return failure(results, err)
		},
	}

	ignoreRedundant = check.PersistentFlags().BoolP("ignore-redundant", "r", false, "ignore redundant settings")

	check.PersistentFlags().SortFlags = false
	check.Flags().SortFlags = false

	checkCfg := &cobra.Command{
		Use:   "cfg",
		Short: "Check cfg.yml in the store source",
		Long:  `Checks cfg.yml for deprecated settings.`,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, args []string) error {
			if *debug {
				fmt.Fprint(os.Stdout, "Checking cfg.yml in the store source: ", store.Label(), "\n")
			}

			results, err := store.Handle(map[string]interface{}{"ignoreRedundant": strconv.FormatBool(*ignoreRedundant)}, "check", "cfg")

			util.PrintResults(results, err)

			printFix(cmd, args, results, err)

			return failure(results, err)
		},
	}

	checkEntities := &cobra.Command{
		Use:   "entities [path]",
		Short: "Check entities in the store source",
		Long: `Checks entity configurations for deprecated, unknown and redundant settings.
To check only a single entity, pass the path to the file relative to the source as argument.`,
		Example: name + " check entities -v -r \n" + name + " check entities -v -r store/entities/services/api.yml",
		Args: func(cmd *cobra.Command, args []string) error {
			if len(args) > 1 {
				return errors.New("only one argument expected")
			}
			//TODO
			isValidPath := true
			if isValidPath {
				return nil
			}
			return fmt.Errorf("invalid entity path specified: %s", args[0])
		},
		RunE: func(cmd *cobra.Command, args []string) error {
			if *debug {
				fmt.Fprint(os.Stdout, "Checking store source: ", store.Label(), "\n")
			}
			path := ""
			if len(args) > 0 {
				path = args[0]
			}

			results, err := store.Handle(map[string]interface{}{"ignoreRedundant": strconv.FormatBool(*ignoreRedundant), "path": path}, "check", "entities")

			util.PrintResults(results, err)

			printFix(cmd, args, results, err)

			return failure(results, err)
		},
	}

	checkValues := &cobra.Command{
		Use:   "values [path]",
		Short: "Check values in the store source",
		Long: `Checks value configurations like stored queries for deprecated settings.
To check only a single value, pass the path to the file relative to the source as argument.`,
		Example: name + " check values -v \n" + name + " check values -v store/values/queries/api/query.json",
		Args: func(cmd *cobra.Command, args []string) error {
			if len(args) > 1 {
				return errors.New("only one argument expected")
			}
			return nil
		},
		RunE: func(cmd *cobra.Command, args []string) error {
			if *debug {
				fmt.Fprint(os.Stdout, "Checking values in the store source: ", store.Label(), "\n")
			}
			path := ""
			if len(args) > 0 {
				path = args[0]
			}

			results, err := store.Handle(map[string]interface{}{"path": path}, "check", "values")

			util.PrintResults(results, err)

			printFix(cmd, args, results, err)

			return failure(results, err)
		},
	}

	checkLayout := &cobra.Command{
		Use:   "layout",
		Short: "Check layout of the store source",
		Long:  `Checks for a deprecated directory layout.`,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, args []string) error {
			if *debug {
				fmt.Fprint(os.Stdout, "Checking layout of store source: ", store.Label(), "\n")
			}

			results, err := store.Handle(map[string]interface{}{"ignoreRedundant": strconv.FormatBool(*ignoreRedundant)}, "check", "layout")

			util.PrintResults(results, err)

			printFix(cmd, args, results, err)

			return failure(results, err)
		},
	}

	check.AddCommand(checkCfg)
	check.AddCommand(checkEntities)
	check.AddCommand(checkValues)
	check.AddCommand(checkLayout)

	return check
}

func printFix(cmd *cobra.Command, args []string, results []xtracfg.Result, err error) {
	if err == nil && xtracfg.HasStatus(results, xtracfg.Warning) {
		fmt.Fprint(os.Stdout, "\n", "Run '", upgradeCommandLine(cmd, args), "' to fix all detected issues.", "\n")
	} else {
		fmt.Fprint(os.Stdout, "\n")
	}
}

func upgradeCommandLine(checkCmd *cobra.Command, args []string) string {
	words := strings.Fields(checkCmd.CommandPath())
	words[1] = "upgrade"
	words = append(words, args...)

	checkCmd.Flags().Visit(func(flag *pflag.Flag) {
		words = append(words, "--"+flag.Name+"="+flag.Value.String())
	})

	return strings.Join(words, " ")
}
