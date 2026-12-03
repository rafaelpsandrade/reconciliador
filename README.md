# Reconciliador

CLI que compara lançamentos internos com um extrato de pagamentos e gera um CSV para revisão. Os exemplos incluídos são fictícios e cobrem valor diferente, moeda diferente e transações presentes em apenas um dos arquivos.

**Java 21 · Picocli · Apache Commons CSV · BigDecimal · JUnit**

## Executar

Com Java 21 e Maven, rode na pasta do projeto:

```sh
mvn verify
java -jar target/reconciliador-1.0.0.jar --ledger examples/ledger.csv --processor examples/processor.csv --output target/conciliacao.csv
```

O exemplo gera cinco registros no relatório, um para cada resultado abaixo. O processo retorna código `1` porque há divergências deliberadas no exemplo.

| Resultado | O que indica |
| --- | --- |
| `MATCH` | Referência, moeda e valor coincidem. |
| `AMOUNT_MISMATCH` | A moeda coincide e o valor difere. |
| `CURRENCY_MISMATCH` | A referência coincide e a moeda difere. |
| `LEDGER_ONLY` | O lançamento existe apenas no livro interno. |
| `PROCESSOR_ONLY` | O lançamento existe apenas no extrato. |

Código de saída `0` indica conciliação sem divergências. `1` indica relatório com divergências. `2` indica entrada inválida ou falha de leitura ou gravação. Use `--help` para ver as opções.

## Contrato e decisões

- Os dois CSVs usam UTF-8 e as colunas `reference`, `amount` e `currency`. A ordem das colunas é livre. Use códigos ISO 4217 e ponto decimal.
- Os valores usam `BigDecimal` com a precisão da moeda. A ferramenta aceita estornos negativos, compara `250` e `250.00` como equivalentes e rejeita entradas que precisariam de arredondamento.
- As referências são únicas por arquivo. O cruzamento usa mapas em memória e o relatório sai em ordem de referência. O programa valida os dois arquivos antes de substituir o relatório, que é gravado por meio de um arquivo temporário.

Os testes cobrem os cinco resultados, referências entre aspas, arquivos com BOM, valores com precisão inválida e preservação do relatório quando a entrada falha.
