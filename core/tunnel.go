package frank

import (
	"context"
	"errors"
	"sync"
	"syscall"
	"time"

	"github.com/metacubex/mihomo/common/utils"
	"github.com/metacubex/mihomo/component/resolver"
	"github.com/metacubex/mihomo/config"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/hub/executor"
	"github.com/metacubex/mihomo/listener/sing_tun"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
	"github.com/metacubex/mihomo/tunnel/statistic"
	"gopkg.in/yaml.v3"
)

func configuration(data []byte) (*config.Config, error) {
	var proxy map[string]any
	if yaml.Unmarshal(data, &proxy) != nil || !usable(proxy) {
		return nil, errors.New("invalid node")
	}
	raw := config.DefaultRawConfig()
	raw.LogLevel = log.SILENT
	raw.Profile.StoreSelected = false
	raw.Proxy = []map[string]any{proxy}
	raw.Rule = []string{"MATCH," + outbound}
	raw.DNS.Enable = true
	raw.DNS.IPv6 = true
	raw.DNS.UseSystemHosts = false
	// Only the exit's own hostname needs a bootstrap resolver outside the VPN.
	raw.DNS.ProxyServerNameserver = []string{"https://223.5.5.5/dns-query", "https://1.1.1.1/dns-query"}
	raw.DNS.DefaultNameserver = raw.DNS.ProxyServerNameserver
	raw.DNS.NameServer = []string{"https://1.1.1.1/dns-query#" + outbound, "https://8.8.8.8/dns-query#" + outbound}
	// Android owns routing. Attach the FD ourselves so a failed stack start is observable.
	raw.Tun.AutoRoute = false
	raw.Tun.AutoDetectInterface = false
	raw.Tun.MTU = 1400
	raw.Tun.DNSHijack = []string{"0.0.0.0:53", "[::]:53"}
	return config.ParseRawConfig(raw)
}

// Start, Verify and Stop run on the same serial worker. Only Interrupt may race.
var active *sing_tun.Listener
var exit C.Proxy
var session context.Context
var cancel context.CancelFunc
var interruptMu sync.Mutex

func Start(home string, data []byte, fd int) error {
	if active != nil || fd <= 0 {
		return errors.New("invalid tunnel")
	}
	C.SetHomeDir(home)
	cfg, err := configuration(data)
	if err != nil {
		return err
	}
	executor.ApplyConfig(cfg, true)
	exit = cfg.Proxies[outbound]
	options := cfg.General.Tun
	options.Enable = true
	// sing-tun closes its own FD; Android retains the original only until Start returns.
	dup, err := syscall.Dup(fd)
	if err != nil {
		Stop()
		return err
	}
	syscall.CloseOnExec(dup)
	options.FileDescriptor = dup
	active, err = sing_tun.New(options, tunnel.Tunnel)
	if err != nil {
		Stop()
		return err
	}
	interruptMu.Lock()
	session, cancel = context.WithCancel(context.Background())
	interruptMu.Unlock()
	return nil
}

func Verify() bool {
	if active == nil || exit == nil {
		return false
	}
	ctx, done := context.WithTimeout(session, 15*time.Second)
	defer done()
	if ips, err := resolver.LookupIPv4(ctx, "www.gstatic.com"); err != nil || len(ips) == 0 {
		return false
	}
	const endpoint = "https://www.gstatic.com/generate_204"
	expected, err := utils.NewUnsignedRanges[uint16]("204")
	if err != nil {
		return false
	}
	_, err = exit.URLTest(ctx, endpoint, expected)
	// URLTest records status mismatches in alive history, not in err.
	return err == nil && ctx.Err() == nil && exit.AliveForTestUrl(endpoint)
}

func Interrupt() {
	interruptMu.Lock()
	defer interruptMu.Unlock()
	if cancel != nil {
		cancel()
	}
}

func Stop() {
	Interrupt()
	if active != nil {
		_ = active.Close()
		active = nil
	}
	if exit != nil {
		tunnel.OnSuspend()
		statistic.DefaultManager.Range(func(conn statistic.Tracker) bool {
			_ = conn.Close()
			return true
		})
		resolver.ResetConnection()
		_ = exit.Close()
		exit = nil
		executor.Shutdown()
	}
}
