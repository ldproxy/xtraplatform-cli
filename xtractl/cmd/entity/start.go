package entity

import (
	"fmt"

	"github.com/interactive-instruments/xtraplatform-cli/xtractl/client"
	"github.com/spf13/cobra"
)

var startIds []string

// Cmd represents the start command
func startCmd(api client.Client, name string, debug *bool) *cobra.Command {
	cmd := &cobra.Command{
		Use:     "start ids...",
		Short:   "Start entity",
		Long:    "Start entity\n\nStart an entity if stopped. This will also reload the configuration files, see 'reload'.",
		Example: name + " entity start id1 -t services",
		Args: func(cmd *cobra.Command, args []string) error {
			if len(args) == 0 {
				return fmt.Errorf("no ids given, at least one entity id is required\n")
			}

			startIds = parseIds(args)

			return nil
		},
		PreRunE: func(cmd *cobra.Command, args []string) error {
			if len(Types) == 0 {
				return fmt.Errorf("no types given, at least one entity type is required\n")
			}
			for _, id := range startIds {
				if !isValidId(id, Entities) {
					return fmt.Errorf("unknown entity id: %s\n", id)
				}
			}

			return nil
		},
		RunE: func(cmd *cobra.Command, args []string) error {
			return api.Start(startIds, Types)
		},
	}

	return cmd
}
