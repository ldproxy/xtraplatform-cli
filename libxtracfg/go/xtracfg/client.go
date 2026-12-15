package xtracfg

/*
#cgo CFLAGS: -I ../../c/include
#cgo LDFLAGS: -L../../c/build -lxtracfg
#cgo windows LDFLAGS: -lxtracfgjni_static_ext
#cgo linux LDFLAGS: -ldl

#include <stdlib.h>
#include "libxtracfg.h"

void progress(char *msg);
*/
import "C"

import (
	_ "embed"
	"encoding/json"
	"errors"
	"fmt"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"unsafe"
)

// needed to trigger a rebuild when libxtracfg.a changes
//
//go:embed libxtracfg.sha1sum
var res string

// Store is
type Store struct {
	source  *string
	driver  *string
	verbose *bool
	debug   *bool
	initErr error
}

var progressListener atomic.Pointer[func(msg string)]

// OnProgress registers the listener for progress messages of running commands, nil removes it.
// The listener is called on the thread executing the command, so it must not block.
func OnProgress(listener func(msg string)) {
	if listener == nil {
		progressListener.Store(nil)
		return
	}
	progressListener.Store(&listener)
}

//export progress
func progress(msg *C.char) {
	if listener := progressListener.Load(); listener != nil {
		(*listener)(C.GoString(msg))
	}
}

func xtracfg_init() error {
	if C.xtracfg_init() != 0 {
		return errors.New("could not start the embedded Java VM")
	}

	C.xtracfg_progress_subscribe((C.progress_callback)(unsafe.Pointer(C.progress)))

	return nil
}

// New is
func New(source *string, driver *string, verbose *bool, debug *bool) *Store {
	return &Store{source: source, driver: driver, debug: debug, verbose: verbose, initErr: xtracfg_init()}
}

// Label is
func (store Store) Label() string {
	label := fmt.Sprintf("%s(%s)", *store.driver, *store.source)

	return label
}

func params(store Store) map[string]interface{} {
	var src string
	if strings.HasPrefix(*store.source, "/") {
		if *store.debug {
			fmt.Printf("Absolute path %s\n", *store.source)
		}
		src = *store.source
	} else {
		path, _ := filepath.Abs(*store.source)
		if *store.debug {
			fmt.Printf("Joined relative path %s -> %s\n", *store.source, path)
		}
		src = path
	}

	return map[string]interface{}{"source": src, "driver": *store.driver, "verbose": strconv.FormatBool(*store.verbose), "debug": strconv.FormatBool(*store.debug)}
}

// Connect is
func (store Store) Connect() error {
	params := params(store)

	response, err := store.request(params, "connect")

	if err == nil && response.Error != nil {
		err = errors.New(*response.Error)
	}

	if err == nil {
		if *store.verbose {
			//PrintResults(*response.Results, err)
			// fmt.Printf("Connected to store source %s\n\n", store.Label())
		}
		return nil
	}

	return fmt.Errorf("Could not connect to store source %s: %s\n", store.Label(), err)
}

// Handle is
func (store Store) Handle(parameters map[string]interface{}, command string, subcommands ...string) ([]Result, error) {
	params := params(store)
	for key, value := range parameters {
		params[key] = value
	}

	response, err := store.request(params, command, subcommands...)

	if err != nil {
		return nil, err
	}

	if response.Error != nil {
		return nil, fmt.Errorf("Error: %s", *response.Error)
	}

	if response.Results == nil {
		return []Result{}, nil
	}

	for i := range *response.Results {
		(*response.Results)[i].Details = response.Details
	}

	return *response.Results, nil
}

func (store Store) request(parameters map[string]interface{}, command string, subcommands ...string) (response *Response, err error) {
	parameters["command"] = command

	if len(subcommands) > 0 {
		parameters["subcommand"] = subcommands[0]
	}

	request, err := json.Marshal(parameters)

	if err != nil {
		return nil, fmt.Errorf("Error: Failed to marshal the request body. %s", err)
	}

	resp := store.Request(request)

	response = &Response{}
	err = json.Unmarshal(resp, response)

	if err != nil {
		return nil, fmt.Errorf("Error: Failed to read the response body. %s", err)
	}

	return response, nil
}

func (store Store) Request(request []byte) (response []byte) {
	if *store.debug {
		fmt.Println("->", string(request))
	}

	response, err := execute(request, store.initErr)

	if err != nil {
		response = errorResponse(err)
	}

	if *store.debug {
		fmt.Println("<-", string(response))
	}

	return response
}

func execute(request []byte, initErr error) ([]byte, error) {
	if initErr != nil {
		return nil, initErr
	}

	command := C.CString(string(request))
	defer C.free(unsafe.Pointer(command))

	var failed C.int
	result := C.xtracfg_execute(command, &failed)

	if result == nil {
		return nil, errors.New("xtracfg_execute returned no result")
	}
	defer C.free(unsafe.Pointer(result))

	if failed != 0 {
		return nil, errors.New(C.GoString(result))
	}

	return []byte(C.GoString(result)), nil
}

func errorResponse(err error) []byte {
	response, _ := json.Marshal(map[string]string{"error": err.Error()})

	return response
}
