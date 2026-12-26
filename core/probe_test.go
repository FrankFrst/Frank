package frank

import (
	"encoding/json"
	"testing"

	C "github.com/metacubex/mihomo/constant"
)

func TestProbeRejectsEmptyRequest(t *testing.T) {
	if _, err := Probe(t.TempDir(), []byte("[]")); err == nil {
		t.Fatal("empty probe request accepted")
	}
}

func TestProbeReportsUnsupportedNodeUnavailable(t *testing.T) {
	C.SetHomeDir(t.TempDir())
	input, err := json.Marshal([]probeNode{{ID: "unsupported", Data: `name: Local
type: direct
server: localhost
port: 80
`}})
	if err != nil {
		t.Fatal(err)
	}
	output, err := Probe(t.TempDir(), input)
	if err != nil {
		t.Fatal(err)
	}
	var results []probeResult
	if err := json.Unmarshal(output, &results); err != nil || len(results) != 1 {
		t.Fatalf("invalid probe result: %v", err)
	}
	if results[0].ID != "unsupported" || results[0].DelayMs != -1 {
		t.Fatalf("unexpected probe result: %+v", results[0])
	}
}
