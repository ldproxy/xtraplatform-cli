package util

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/gorilla/websocket"
)

type fakeProgress struct {
	listener atomic.Pointer[func(msg string)]
}

func (p *fakeProgress) subscribe(listener func(msg string)) {
	if listener == nil {
		p.listener.Store(nil)
		return
	}
	p.listener.Store(&listener)
}

func (p *fakeProgress) send(msg string) {
	if listener := p.listener.Load(); listener != nil {
		(*listener)(msg)
	}
}

func startServer(t *testing.T, execute executeFunc, progress *fakeProgress) string {
	t.Helper()
	server := httptest.NewServer(newLimitHandler(1, websocketHandler(execute, progress.subscribe)))
	t.Cleanup(server.Close)
	return "ws" + strings.TrimPrefix(server.URL, "http")
}

func dial(t *testing.T, url string) *websocket.Conn {
	t.Helper()
	var lastErr error
	for range 50 {
		conn, _, err := websocket.DefaultDialer.Dial(url, nil)
		if err == nil {
			return conn
		}
		lastErr = err
		time.Sleep(10 * time.Millisecond)
	}
	t.Fatalf("dial: %v", lastErr)
	return nil
}

func request(t *testing.T, conn *websocket.Conn, msg string) []string {
	t.Helper()
	if err := conn.WriteMessage(websocket.TextMessage, []byte(msg)); err != nil {
		t.Fatalf("write: %v", err)
	}
	conn.SetReadDeadline(time.Now().Add(5 * time.Second))
	var received []string
	for {
		_, data, err := conn.ReadMessage()
		if err != nil {
			t.Fatalf("read: %v (received so far: %v)", err, received)
		}
		received = append(received, string(data))
		if strings.HasPrefix(string(data), "response:") {
			return received
		}
	}
}

func echoWithProgress(progress *fakeProgress, count int) executeFunc {
	return func(req []byte) []byte {
		for i := range count {
			progress.send(fmt.Sprintf("progress:%d", i))
		}
		return []byte("response:" + string(req))
	}
}

func TestPlainHttpRequestFailsAndServerStaysUsable(t *testing.T) {
	progress := &fakeProgress{}
	url := startServer(t, echoWithProgress(progress, 0), progress)

	resp, err := http.Get("http" + strings.TrimPrefix(url, "ws"))
	if err != nil {
		t.Fatalf("get: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode < 400 {
		t.Fatalf("plain HTTP request got status %d, want an error", resp.StatusCode)
	}

	conn := dial(t, url)
	defer conn.Close()
	if got := request(t, conn, "a"); got[len(got)-1] != "response:a" {
		t.Fatalf("got %v", got)
	}
}

func TestProgressAndResponsesDoNotRace(t *testing.T) {
	progress := &fakeProgress{}
	url := startServer(t, echoWithProgress(progress, 5), progress)

	conn := dial(t, url)
	defer conn.Close()

	for i := range 20 {
		msg := fmt.Sprintf("req%d", i)
		got := request(t, conn, msg)
		if got[len(got)-1] != "response:"+msg {
			t.Fatalf("got %v", got)
		}
		if len(got) != 6 {
			t.Fatalf("expected 5 progress messages before the response, got %v", got)
		}
	}
}

func TestProgressFloodIsDroppedInsteadOfBlocking(t *testing.T) {
	progress := &fakeProgress{}
	url := startServer(t, echoWithProgress(progress, 10_000), progress)

	conn := dial(t, url)
	defer conn.Close()

	got := request(t, conn, "flood")
	if got[len(got)-1] != "response:flood" {
		t.Fatalf("got %v", got[len(got)-1])
	}
}

func TestNextClientWorksAfterDisconnect(t *testing.T) {
	progress := &fakeProgress{}
	url := startServer(t, echoWithProgress(progress, 2), progress)

	first := dial(t, url)
	request(t, first, "first")
	first.Close()

	second := dial(t, url)
	defer second.Close()
	got := request(t, second, "second")
	if len(got) != 3 || got[2] != "response:second" {
		t.Fatalf("got %v", got)
	}
}

func TestProgressAfterDisconnectDoesNotBlock(t *testing.T) {
	progress := &fakeProgress{}
	var stale func(msg string)
	subscribe := func(listener func(msg string)) {
		if listener != nil {
			stale = listener
		}
		progress.subscribe(listener)
	}
	finished := make(chan struct{})
	handler := websocketHandler(echoWithProgress(progress, 0), subscribe)
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		defer close(finished)
		handler(w, r)
	}))
	defer server.Close()

	conn := dial(t, "ws"+strings.TrimPrefix(server.URL, "http"))
	request(t, conn, "x")
	conn.Close()
	<-finished

	if progress.listener.Load() != nil {
		t.Fatal("listener still subscribed after disconnect")
	}

	done := make(chan struct{})
	go func() {
		for range 1000 {
			stale("late")
		}
		close(done)
	}()
	select {
	case <-done:
	case <-time.After(2 * time.Second):
		t.Fatal("stale progress listener blocked")
	}
}

func TestLimitHandlerReturnsTokenAfterPanic(t *testing.T) {
	calls := 0
	handler := newLimitHandler(1, http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		panic("boom")
	}))

	for range 2 {
		func() {
			defer func() { recover() }()
			handler.ServeHTTP(httptest.NewRecorder(), httptest.NewRequest(http.MethodGet, "/", nil))
		}()
	}

	if calls != 2 {
		t.Fatalf("handler called %d times, want 2 (second request was rejected as busy)", calls)
	}
}
