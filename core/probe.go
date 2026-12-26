package frank

import (
	"context"
	"encoding/json"
	"errors"
	"sync"
	"time"

	"github.com/metacubex/mihomo/adapter"
	"github.com/metacubex/mihomo/common/utils"
	C "github.com/metacubex/mihomo/constant"
	"gopkg.in/yaml.v3"
)

type probeNode struct {
	ID   string `json:"id"`
	Data string `json:"data"`
}

type probeResult struct {
	ID      string `json:"id"`
	DelayMs int64  `json:"delayMs"`
}

// Probe tests every imported node through mihomo without starting an Android TUN.
func Probe(home string, payload []byte) ([]byte, error) {
	if active != nil || exit != nil {
		return nil, errors.New("cannot test nodes while a VPN is active")
	}
	if len(payload) > 4<<20 {
		return nil, errors.New("probe request is too large")
	}
	var nodes []probeNode
	if err := json.Unmarshal(payload, &nodes); err != nil || len(nodes) == 0 {
		return nil, errors.New("invalid probe request")
	}
	C.SetHomeDir(home)
	expected, err := utils.NewUnsignedRanges[uint16]("204")
	if err != nil {
		return nil, err
	}
	results := make([]probeResult, len(nodes))
	workers := make(chan struct{}, 4)
	var wait sync.WaitGroup
	for i, node := range nodes {
		workers <- struct{}{}
		wait.Add(1)
		go func(i int, node probeNode) {
			defer wait.Done()
			defer func() { <-workers }()
			results[i] = probeResult{ID: node.ID, DelayMs: probeOne(node.Data, expected)}
		}(i, node)
	}
	wait.Wait()
	encoded, err := json.Marshal(results)
	return encoded, err
}

func probeOne(data string, expected utils.IntRanges[uint16]) int64 {
	if len(data) == 0 || len(data) > 1<<20 {
		return -1
	}
	var config map[string]any
	if yaml.Unmarshal([]byte(data), &config) != nil || !usable(config) {
		return -1
	}
	proxy, err := adapter.ParseProxy(config)
	if err != nil {
		return -1
	}
	defer proxy.Close()
	ctx, cancel := context.WithTimeout(context.Background(), 7*time.Second)
	defer cancel()
	delay, err := proxy.URLTest(ctx, C.DefaultTestURL, expected)
	if err != nil || ctx.Err() != nil {
		return -1
	}
	return int64(delay)
}
