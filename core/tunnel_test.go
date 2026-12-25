package frank

import (
	"encoding/json"
	"testing"

	C "github.com/metacubex/mihomo/constant"
)

func TestKittyProfile(t *testing.T) {
	C.SetHomeDir(t.TempDir())
	body := []byte(`
external-controller: 0.0.0.0:9090
mixed-port: 8080
rules: [MATCH,DIRECT]
proxies:
  - {name: 本地, type: direct, server: localhost, port: 80}
  - {name: 空节点, type: ss, server: '', port: 0}
  - {name: 日本 · 东京 01, type: ss, server: jp.example.org, port: 443, cipher: aes-128-gcm, password: test-only, udp: true}
  - {name: 失效, type: unsupported}
`)
	payload, err := Import(body)
	if err != nil {
		t.Fatal(err)
	}
	var nodes []entry
	if json.Unmarshal(payload, &nodes) != nil || len(nodes) != 1 || nodes[0].Name != "日本 · 东京 01" {
		t.Fatal("expected one supported node with the original label")
	}
	cfg, err := configuration([]byte(nodes[0].Data))
	if err != nil {
		t.Fatal(err)
	}
	if cfg.Proxies[outbound] == nil || len(cfg.Rules) != 1 || cfg.Rules[0].Adapter() != outbound || cfg.General.MixedPort != 0 {
		t.Fatal("remote routing or listener configuration was imported")
	}
	if !cfg.DNS.Enable || len(cfg.DNS.NameServer) == 0 || cfg.DNS.NameServer[0].ProxyName != outbound || cfg.General.Tun.AutoRoute {
		t.Fatal("expected proxied DNS and Android routing")
	}
	if Verify() {
		t.Fatal("must not report protection without a tunnel")
	}
}

func TestRejectInvalidSubscriptions(t *testing.T) {
	for _, text := range []string{"", "not yaml", "proxies: []", "proxies: [{name: test, type: direct}]", "proxies: ["} {
		if _, err := Import([]byte(text)); err == nil {
			t.Error("invalid profile accepted")
		}
	}
}
