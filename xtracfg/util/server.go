package util

import (
	"log"
	"net/http"
	"time"

	"github.com/gorilla/websocket"
	"github.com/interactive-instruments/xtraplatform-cli/libxtracfg/go/xtracfg"
)

const (
	outgoingBuffer = 16
	writeTimeout   = 10 * time.Second
)

type executeFunc func(request []byte) (response []byte)

type progressSubscriber func(listener func(msg string))

func OpenWebsocket(store xtracfg.Store, port string) {
	handler := newLimitHandler(1, websocketHandler(store.Request, xtracfg.OnProgress))

	log.Fatal(http.ListenAndServe(port, handler))
}

var upgrader = websocket.Upgrader{
	ReadBufferSize:  1024,
	WriteBufferSize: 1024,
	CheckOrigin:     func(r *http.Request) bool { return true },
}

func websocketHandler(execute executeFunc, onProgress progressSubscriber) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		ws, err := upgrader.Upgrade(w, r, nil)
		if err != nil {
			log.Println(err)
			return
		}
		defer ws.Close()

		log.Println("Client Connected")

		serve(ws, execute, onProgress)

		log.Println("Client Disconnected")
	}
}

// serve funnels progress messages and responses through one writer goroutine,
// because a websocket connection supports only one concurrent writer.
// Progress is dropped when the writer can't keep up, so it never blocks the running command.
func serve(ws *websocket.Conn, execute executeFunc, onProgress progressSubscriber) {
	outgoing := make(chan []byte, outgoingBuffer)
	stop := make(chan struct{})
	writerDone := make(chan struct{})

	go writer(ws, outgoing, stop, writerDone)

	onProgress(func(msg string) {
		select {
		case outgoing <- []byte(msg):
		default:
		}
	})

	defer func() {
		onProgress(nil)
		close(stop)
		<-writerDone
	}()

	for {
		_, request, err := ws.ReadMessage()
		if err != nil {
			log.Println("ERR1", err)
			return
		}

		response := execute(request)

		select {
		case outgoing <- response:
		case <-writerDone:
			return
		}
	}
}

func writer(ws *websocket.Conn, outgoing <-chan []byte, stop <-chan struct{}, done chan<- struct{}) {
	defer close(done)

	for {
		select {
		case msg := <-outgoing:
			ws.SetWriteDeadline(time.Now().Add(writeTimeout))
			if err := ws.WriteMessage(websocket.TextMessage, msg); err != nil {
				log.Println("ERR3", err)
				return
			}
		case <-stop:
			return
		}
	}
}

type limitHandler struct {
	connc   chan struct{}
	handler http.Handler
}

func (h *limitHandler) ServeHTTP(w http.ResponseWriter, req *http.Request) {
	select {
	case <-h.connc:
		defer func() { h.connc <- struct{}{} }()
		h.handler.ServeHTTP(w, req)
	default:
		http.Error(w, "503 too busy", http.StatusServiceUnavailable)
	}
}
func newLimitHandler(maxConns int, handler http.Handler) http.Handler {
	h := &limitHandler{
		connc:   make(chan struct{}, maxConns),
		handler: handler,
	}
	for i := 0; i < maxConns; i++ {
		h.connc <- struct{}{}
	}
	return h
}
