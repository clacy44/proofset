# Storage

Name a bucket and the app keeps everything in Amazon S3. Put the bucket in the `.env` of the data folder (or in the environment):

```
S3_BUCKET=example-proofset-bucket
S3_PREFIX=proofset
```

- `S3_PREFIX` is optional and defaults to `proofset`.
- The region and the sign-in are not read from `.env`: the AWS SDK finds them itself. Set `AWS_REGION` (or a region in `~/.aws/config`) and sign in with `aws login` before starting (`src/main/kotlin/pipeline/storage/impl/S3ObjectStore.kt`).
- The bucket must already exist. The account needs to list the bucket and read, write and delete objects under the prefix.

## What the app does with a bucket

- It writes S3 first and the local copy second. The local working copy, `workspace-s3\<bucket>\<prefix>` in the data folder, is leveled with the bucket at every start (`src/main/kotlin/studio/workspace/BucketSync.kt`, `src/main/kotlin/studio/workspace/WorkspaceMirror.kt`).
- It stops, and the window says why, when the bucket cannot be used. It does not fall back to a folder. The sentences are specific:
  - "There is no valid AWS sign-in: it is missing or it has expired. Sign in again (run aws login) and try again."
  - "No AWS region is set. Set the AWS_REGION environment variable, or set a region in ~/.aws/config."
  - "The bucket ... was not found."
  - "AWS cannot be reached."
  - "AWS did not allow this."
- It refuses a bucket that holds objects but no `workspace.json`. That file is written last by the first start, so a bucket without it holds a first start that did not finish, and the app will not seed into it. The message names two ways out: use another `S3_PREFIX`, or remove the objects (`src/main/kotlin/studio/workspace/BucketSync.kt` : `unfinishedFirstStart`).
- Each call to S3 has 10 seconds per try and 30 seconds in all.

With no `S3_BUCKET` the plain `workspace` folder in the data folder is the record, and the page says so. The layout of the keys is in [ARCHITECTURE.md](ARCHITECTURE.md#what-is-stored-where).
