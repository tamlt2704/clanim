Put your network's root CA certificates here (PEM, one per `.crt` file) if HTTPS goes
through a company proxy that re-signs traffic. They are added to the image's trust store
(system, Java, Node). `.crt` files in this folder are not committed.

On Windows, export them with PowerShell, e.g.:

    Get-ChildItem Cert:\LocalMachine\Root, Cert:\LocalMachine\CA |
      Where-Object { $_.Subject -match "YourCompany" } | ForEach-Object -Begin { $i = 0 } -Process { $i++
        "-----BEGIN CERTIFICATE-----`n" + [Convert]::ToBase64String($_.RawData, "InsertLineBreaks") +
        "`n-----END CERTIFICATE-----" | Set-Content "corp-$i.crt" }

Check: `openssl s_client -connect repo.clojars.org:443 -CAfile <(cat *.crt)` says `Verify return code: 0`.
