rm -f .forkci.sh .github/workflows/fork-run.yml
sw_vers; sysctl net.inet.tcp.sendspace net.inet.tcp.recvspace 2>/dev/null
sudo tcpdump -i lo0 -s 80 -U -w /tmp/lo.pcap tcp 2>/dev/null &
sleep 2
javac -d /tmp/repro probe/Repro.java && timeout_cmd= && java -cp /tmp/repro Repro 150
sudo pkill tcpdump; ls -lh /tmp/lo.pcap
