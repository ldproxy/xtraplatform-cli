import { test } from "node:test";
import assert from "node:assert/strict";
import { connect, Error, Response, TransportCreator } from "../src";

const receive = (response: Response) =>
  new Promise<{ success?: Response; error?: Error }>((resolve) => {
    let listener: ((response: Response) => void) | undefined;
    const transport: TransportCreator = () => async () => {
      return {
        send: async () => listener?.(response),
        listen: async (handler) => {
          listener = handler;
        },
        stop: async () => {},
      };
    };
    const xtracfg = connect(transport);

    xtracfg
      .listen(
        (success) => resolve({ success }),
        (error) => resolve({ error })
      )
      .then(() => xtracfg.send({ command: "any" }));
  });

test("check findings with errors reach the success handler", async () => {
  const response = {
    details: { path: "entities/instances/providers/foo.yml" },
    results: [
      {
        status: "ERROR",
        message: "Entity configuration has errors: entities/instances/providers/foo.yml",
      },
      {
        status: "INFO",
        message: "  - $.types.my-type.label: array found, [string, number, boolean, null] expected",
      },
    ],
  };

  assert.deepEqual(await receive(response), { success: response });
});

test("a failed check command reaches the error handler", async () => {
  const response = { error: "Not connected to store" };

  assert.deepEqual(await receive(response), {
    error: { notification: "Not connected to store" },
  });
});

test("connection failures still map to form fields", async () => {
  const response = {
    results: [{ status: "ERROR", message: "database foo does not exist" }],
  };

  assert.deepEqual(await receive(response), {
    error: { fields: { database: "database foo does not exist" } },
  });
});
