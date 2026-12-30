// Package serve passes connections to the node's ports on to addresses the device reaches.
package serve

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"strconv"
	"strings"
	"sync"
	"time"
)

const dialTimeout = 15 * time.Second

// Ports are the node's open ports. The zero value has none.
type Ports struct {
	mu   sync.Mutex
	open map[int]port
}

type port struct {
	target string
	close  func()
}

// Set makes wanted, a target for each port, the open ones. It opens new ports with listen. A port that
// goes, or gets another target, closes with its connections. The others keep theirs. A port that fails
// to open doesn't keep the rest from it.
func (p *Ports) Set(wanted map[int]string, listen func(port int) (net.Listener, error)) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	for number, open := range p.open {
		if target, ok := wanted[number]; !ok || target != open.target {
			open.close()
			delete(p.open, number)
		}
	}
	var failed []error
	for number, target := range wanted {
		if _, ok := p.open[number]; ok {
			continue
		}
		listener, err := listen(number)
		if err != nil {
			failed = append(failed, fmt.Errorf("port %d: %w", number, err))
			continue
		}
		ctx, cancel := context.WithCancel(context.Background())
		if p.open == nil {
			p.open = map[int]port{}
		}
		p.open[number] = port{target, func() {
			// At once, so the port can open again.
			listener.Close()
			cancel()
		}}
		go accept(ctx, listener, target)
	}
	return errors.Join(failed...)
}

func accept(ctx context.Context, listener net.Listener, target string) {
	for {
		conn, err := listener.Accept()
		if err != nil {
			return
		}
		go pass(ctx, conn, target)
	}
}

// pass connects conn to target until either ends or ctx is done.
func pass(ctx context.Context, conn net.Conn, target string) {
	defer conn.Close()
	dialer := net.Dialer{Timeout: dialTimeout}
	other, err := dialer.DialContext(ctx, "tcp", target)
	if err != nil {
		return
	}
	defer other.Close()
	stop := context.AfterFunc(ctx, func() {
		conn.Close()
		other.Close()
	})
	defer stop()
	join(conn, other)
}

// join copies between two connections until both sides are done sending, or one breaks. A side that is
// done can still wait for its answer.
func join(a, b net.Conn) {
	ended := make(chan bool, 2)
	go func() { ended <- send(a, b) }()
	go func() { ended <- send(b, a) }()
	if <-ended {
		<-ended
	}
}

// send copies from one connection to the other, and passes on that it is done. It returns false when
// that failed.
func send(to, from net.Conn) bool {
	if _, err := io.Copy(to, from); err != nil {
		return false
	}
	half, ok := to.(interface{ CloseWrite() error })
	return ok && half.CloseWrite() == nil
}

// Parse reads ports as Settings > Tailscale writes them, such as "22:localhost:22 8080:[fd00::5]:80".
func Parse(text string) (map[int]string, error) {
	ports := map[int]string{}
	for _, each := range strings.Fields(text) {
		number, target, _ := strings.Cut(each, ":")
		parsed, err := strconv.ParseUint(number, 10, 16)
		if err != nil || parsed == 0 {
			return nil, fmt.Errorf("no port in %q", each)
		}
		if _, _, err := net.SplitHostPort(target); err != nil {
			return nil, err
		}
		ports[int(parsed)] = target
	}
	return ports, nil
}
