package serve

import (
	"context"
	"errors"
	"io"
	"maps"
	"net"
	"testing"
	"time"
)

// answers starts a server that says text to each connection and keeps it open. It returns its address.
func answers(t *testing.T, text string) string {
	t.Helper()
	listener := loopback(t)
	go func() {
		for {
			conn, err := listener.Accept()
			if err != nil {
				return
			}
			// Also keeps the connection from being collected, which would close it.
			t.Cleanup(func() { conn.Close() })
			io.WriteString(conn, text)
		}
	}()
	return listener.Addr().String()
}

func loopback(t *testing.T) net.Listener {
	t.Helper()
	listener, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { listener.Close() })
	return listener
}

// node stands in for the tailnet: each of its ports is a loopback port of its own. As there, a port
// can't open again before it is closed.
type node struct {
	t       *testing.T
	ports   Ports
	address map[int]string
}

func newNode(t *testing.T) *node {
	n := &node{t: t, address: map[int]string{}}
	t.Cleanup(func() { n.ports.Set(nil, n.listen) })
	return n
}

func (n *node) listen(port int) (net.Listener, error) {
	if port == 1 {
		return nil, errors.New("taken")
	}
	if address, ok := n.address[port]; ok {
		return net.Listen("tcp", address)
	}
	listener := loopback(n.t)
	n.address[port] = listener.Addr().String()
	return listener, nil
}

func (n *node) dial(port int) (net.Conn, error) {
	conn, err := net.Dial("tcp", n.address[port])
	if err == nil {
		conn.SetDeadline(time.Now().Add(5 * time.Second))
		n.t.Cleanup(func() { conn.Close() })
	}
	return conn, err
}

// reads expects the server behind port to say want, and returns the connection.
func (n *node) reads(port int, want string) net.Conn {
	n.t.Helper()
	conn, err := n.dial(port)
	if err != nil {
		n.t.Fatal(err)
	}
	got := make([]byte, len(want))
	if _, err := io.ReadFull(conn, got); err != nil || string(got) != want {
		n.t.Fatalf("port %d: got %q, %v, want %q", port, got, err, want)
	}
	return conn
}

func ended(conn net.Conn) bool {
	_, err := conn.Read(make([]byte, 1))
	var timeout net.Error
	return err != nil && !(errors.As(err, &timeout) && timeout.Timeout())
}

func TestPassesConnectionsOn(t *testing.T) {
	n := newNode(t)
	if err := n.ports.Set(map[int]string{22: answers(t, "ssh"), 80: answers(t, "web")}, n.listen); err != nil {
		t.Fatal(err)
	}
	n.reads(22, "ssh")
	n.reads(80, "web")
}

func TestClosesWhatGoesAndKeepsTheRest(t *testing.T) {
	n := newNode(t)
	ssh, web, other := answers(t, "ssh"), answers(t, "web"), answers(t, "other")
	n.ports.Set(map[int]string{22: ssh, 80: web, 443: web}, n.listen)
	kept, gone, moved := n.reads(22, "ssh"), n.reads(80, "web"), n.reads(443, "web")

	if err := n.ports.Set(map[int]string{22: ssh, 443: other}, n.listen); err != nil {
		t.Fatal(err)
	}
	if !ended(gone) || !ended(moved) {
		t.Error("a connection outlived its port")
	}
	if _, err := n.dial(80); err == nil {
		t.Error("port 80 is still open")
	}
	n.reads(443, "other")
	kept.SetDeadline(time.Now().Add(100 * time.Millisecond))
	if ended(kept) {
		t.Error("a port that stayed lost its connection")
	}
}

func TestOpensTheRestWhenOneFails(t *testing.T) {
	n := newNode(t)
	if err := n.ports.Set(map[int]string{1: "127.0.0.1:1", 22: answers(t, "ssh")}, n.listen); err == nil {
		t.Error("no error for the port that failed")
	}
	n.reads(22, "ssh")
}

func TestAnswersAClientThatIsDoneSending(t *testing.T) {
	n := newNode(t)
	server := loopback(t)
	go func() {
		conn, err := server.Accept()
		if err != nil {
			return
		}
		defer conn.Close()
		request, _ := io.ReadAll(conn)
		io.WriteString(conn, "got "+string(request))
	}()
	n.ports.Set(map[int]string{80: server.Addr().String()}, n.listen)
	conn, err := n.dial(80)
	if err != nil {
		t.Fatal(err)
	}
	io.WriteString(conn, "request")
	conn.(*net.TCPConn).CloseWrite()
	if got, err := io.ReadAll(conn); err != nil || string(got) != "got request" {
		t.Errorf("got %q, %v", got, err)
	}
}

func TestCancelEndsAConnectionToASilentServer(t *testing.T) {
	server, node := loopback(t), loopback(t)
	client, err := net.Dial("tcp", node.Addr().String())
	if err != nil {
		t.Fatal(err)
	}
	defer client.Close()
	conn, err := node.Accept()
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	passed := make(chan struct{})
	go func() {
		pass(ctx, conn, server.Addr().String())
		close(passed)
	}()
	other, err := server.Accept()
	if err != nil {
		t.Fatal(err)
	}
	defer other.Close()
	client.(*net.TCPConn).CloseWrite()
	// Returns once the server knows that the client is done sending.
	io.ReadAll(other)

	cancel()
	select {
	case <-passed:
	case <-time.After(5 * time.Second):
		t.Error("the connection to the server is still open")
	}
}

func TestClosesTheConnectionWhenNothingAnswers(t *testing.T) {
	n := newNode(t)
	dead := loopback(t)
	dead.Close()
	n.ports.Set(map[int]string{22: dead.Addr().String()}, n.listen)
	conn, err := n.dial(22)
	if err != nil {
		t.Fatal(err)
	}
	if !ended(conn) {
		t.Error("the connection stayed open")
	}
}

func TestParse(t *testing.T) {
	got, err := Parse("22:localhost:22 8080:[fd00::5]:80")
	if want := map[int]string{22: "localhost:22", 8080: "[fd00::5]:80"}; err != nil || !maps.Equal(got, want) {
		t.Errorf("got %v, %v, want %v", got, err, want)
	}
	if got, err := Parse(""); err != nil || len(got) != 0 {
		t.Errorf("got %v, %v, want none", got, err)
	}
	for _, text := range []string{"22", "0:localhost:22", "70000:localhost:22", "22:localhost", "80:bad]:80", "80:[bad:80"} {
		if _, err := Parse(text); err == nil {
			t.Errorf("%q: no error", text)
		}
	}
}
