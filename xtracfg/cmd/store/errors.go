package store

import (
	"errors"

	"github.com/interactive-instruments/xtraplatform-cli/libxtracfg/go/xtracfg"
)

// ErrReported signals a failure whose details were already printed.
var ErrReported = errors.New("failed")

func failure(results []xtracfg.Result, err error) error {
	if err != nil || xtracfg.HasStatus(results, xtracfg.Error) {
		return ErrReported
	}

	return nil
}
