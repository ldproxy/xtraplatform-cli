package entity

import (
	"net/http"
	"net/http/httptest"
	"net/url"
	"reflect"
	"strconv"
	"testing"

	"github.com/interactive-instruments/xtraplatform-cli/xtractl/client"
	"github.com/spf13/cobra"
)

func testApi(t *testing.T, requests *[]url.Values) client.Client {
	t.Helper()
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		*requests = append(*requests, r.URL.Query())
	}))
	t.Cleanup(server.Close)

	serverURL, _ := url.Parse(server.URL)
	host := serverURL.Hostname()
	port, _ := strconv.Atoi(serverURL.Port())
	password := ""
	debug := false

	return *client.New(&host, &port, &password, &debug)
}

func run(cmd *cobra.Command, args ...string) error {
	Entities = []client.Entity{{Id: "a", Typ: "services"}, {Id: "b", Typ: "services"}}
	Types = []string{"*"}
	cmd.SetArgs(args)
	cmd.SilenceErrors = true
	cmd.SilenceUsage = true

	return cmd.Execute()
}

func TestParseIdsSplitsAllArguments(t *testing.T) {
	got := parseIds([]string{"a", "b, c"})

	if want := []string{"a", "b", "c"}; !reflect.DeepEqual(got, want) {
		t.Errorf("parseIds = %v, want %v", got, want)
	}
}

func TestReloadActsOnAllIds(t *testing.T) {
	var requests []url.Values
	debug := false

	if err := run(reloadCmd(testApi(t, &requests), "xtractl", &debug), "a", "b"); err != nil {
		t.Fatal(err)
	}

	if len(requests) != 1 || requests[0].Get("ids") != "a,b" {
		t.Errorf("requests = %v", requests)
	}
}

func TestStopRejectsUnknownId(t *testing.T) {
	var requests []url.Values
	debug := false

	if err := run(stopCmd(testApi(t, &requests), "xtractl", &debug), "typo"); err == nil {
		t.Error("expected an error for an unknown id")
	}
	if len(requests) != 0 {
		t.Errorf("server was called: %v", requests)
	}
}

func TestStartFailsWhenServerFails(t *testing.T) {
	debug := false
	host := "127.0.0.1"
	port := 1
	password := ""
	unreachable := *client.New(&host, &port, &password, &debug)

	if err := run(startCmd(unreachable, "xtractl", &debug), "a"); err == nil {
		t.Error("expected an error for an unreachable server")
	}
}
