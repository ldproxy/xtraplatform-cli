package client

import (
	"net/http"
	"net/http/httptest"
	"net/url"
	"strconv"
	"testing"
)

func newTestClient(t *testing.T, handler http.HandlerFunc) *Client {
	t.Helper()
	server := httptest.NewServer(handler)
	t.Cleanup(server.Close)

	serverURL, err := url.Parse(server.URL)
	if err != nil {
		t.Fatal(err)
	}
	host := serverURL.Hostname()
	port, err := strconv.Atoi(serverURL.Port())
	if err != nil {
		t.Fatal(err)
	}
	password := ""
	debug := false

	return New(&host, &port, &password, &debug)
}

func TestReloadKeepsSpecialCharactersInIds(t *testing.T) {
	var query url.Values
	client := newTestClient(t, func(w http.ResponseWriter, r *http.Request) {
		query = r.URL.Query()
	})

	err := client.Reload([]string{"a+b", "c&d", "e f"}, []string{"services"}, true)

	if err != nil {
		t.Fatal(err)
	}
	if got := query.Get("ids"); got != "a+b,c&d,e f" {
		t.Errorf("ids = %q", got)
	}
	if got := query.Get("types"); got != "services" {
		t.Errorf("types = %q", got)
	}
	if got := query.Get("force"); got != "true" {
		t.Errorf("force = %q", got)
	}
	if len(query) != 3 {
		t.Errorf("unexpected parameters: %v", query)
	}
}

func TestPurgeTileCacheEscapesParameters(t *testing.T) {
	var query url.Values
	client := newTestClient(t, func(w http.ResponseWriter, r *http.Request) {
		query = r.URL.Query()
	})

	err := client.PurgeTileCache("api&x=1", "col 1", "", []string{"8", "49", "9", "50"})

	if err != nil {
		t.Fatal(err)
	}
	want := url.Values{"api": {"api&x=1"}, "collection": {"col 1"}, "bbox": {"8,49,9,50"}}
	if query.Encode() != want.Encode() {
		t.Errorf("query = %v, want %v", query, want)
	}
}

func TestErrorStatusIsReturned(t *testing.T) {
	client := newTestClient(t, func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusInternalServerError)
	})

	if err := client.Start([]string{"a"}, []string{"services"}); err == nil {
		t.Error("expected an error for status 500")
	}
}

func TestHttpClientHasTimeout(t *testing.T) {
	client := newTestClient(t, func(w http.ResponseWriter, r *http.Request) {})

	if client.httpClient.Timeout == 0 {
		t.Error("http client has no timeout")
	}
}
