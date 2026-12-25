package frank

import (
	"encoding/json"
	"errors"
	"fmt"
	"strconv"
	"strings"

	"github.com/metacubex/mihomo/adapter"
	"github.com/metacubex/mihomo/log"
	"gopkg.in/yaml.v3"
)

const outbound = "FrankExit"

type entry struct {
	Name     string `json:"name"`
	Protocol string `json:"protocol"`
	// Pass the original YAML types back to Go without a JSON number conversion.
	Data string `json:"data"`
}

func init() { log.SetLevel(log.SILENT) }

// Never apply a remote configuration. Only import individual proxy records.
func Import(body []byte) ([]byte, error) {
	var subscription struct {
		Proxies []map[string]any `yaml:"proxies"`
	}
	if len(body) > 2<<20 || yaml.Unmarshal(body, &subscription) != nil {
		return nil, errors.New("invalid Clash subscription")
	}
	var nodes []entry
	for _, proxy := range subscription.Proxies {
		name, _ := proxy["name"].(string)
		kind, _ := proxy["type"].(string)
		if !usable(proxy) {
			continue
		}
		data, err := yaml.Marshal(proxy)
		if err == nil {
			nodes = append(nodes, entry{strings.TrimSpace(name), kind, string(data)})
		}
	}
	if len(nodes) == 0 {
		return nil, errors.New("no usable proxy")
	}
	return json.Marshal(nodes)
}

func usable(proxy map[string]any) (ok bool) {
	defer func() {
		if recover() != nil {
			ok = false
		}
	}()
	name, _ := proxy["name"].(string)
	host, _ := proxy["server"].(string)
	port, err := strconv.Atoi(fmt.Sprint(proxy["port"]))
	if strings.TrimSpace(name) == "" || strings.TrimSpace(host) == "" || err != nil || port < 1 || port > 65535 {
		return false
	}
	switch proxy["type"] {
	case "ss", "ssr", "trojan", "vmess", "vless", "hysteria", "hysteria2", "tuic", "anytls", "snell":
	default:
		return false
	}
	// Reject local file references and chained outbounds from untrusted nodes.
	for key := range proxy {
		switch strings.ToLower(strings.ReplaceAll(key, "_", "-")) {
		case "certificate", "private-key", "dialer-proxy", "interface-name", "routing-mark":
			return false
		}
	}
	proxy["name"] = outbound
	parsed, err := adapter.ParseProxy(proxy)
	if err != nil {
		return false
	}
	_ = parsed.Close()
	return true
}
