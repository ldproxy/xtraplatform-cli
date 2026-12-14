package entity

import (
	"fmt"

	"github.com/interactive-instruments/xtraplatform-cli/xtractl/client"
	"github.com/spf13/cobra"
)

var stopIds []string

// Cmd represents the stop command
func stopCmd(api client.Client, name string, debug *bool) *cobra.Command {
	cmd := &cobra.Command{
		Use:     "stop ids...",
		Short:   "Stop entity",
		Long:    "Stop entity\n\nStop an entity if running.",
		Example: name + " entity stop id1 -t services",
		Args: func(cmd *cobra.Command, args []string) error {
			if len(args) == 0 {
				return fmt.Errorf("no ids given, at least one entity id is required\n")
			}

			stopIds = parseIds(args)

			return nil
		},
		PreRunE: func(cmd *cobra.Command, args []string) error {
			if len(Types) == 0 {
				return fmt.Errorf("no types given, at least one entity type is required\n")
			}
			for _, id := range stopIds {
				if !isValidId(id, Entities) {
					return fmt.Errorf("unknown entity id: %s\n", id)
				}
			}

			return nil
		},
		RunE: func(cmd *cobra.Command, args []string) error {
			return api.Stop(stopIds, Types)
		},
	}

	return cmd
}
